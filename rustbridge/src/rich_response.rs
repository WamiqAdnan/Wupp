//! Meta AI's newer answers, called "rich responses" (#677).
//!
//! Meta AI used to answer with ordinary text. It now sends a list of parts: text, code, tables,
//! formulas, pictures and places. Wupp didn't know this kind of message and dropped it, so only
//! your own questions showed up. This turns the parts into one text the chat can draw.
//!
//! Text comes as Markdown, which is changed to WhatsApp's own marks (`**bold**` to `*bold*`).
//! Nothing here talks to WhatsApp or opens a link; links are only passed on as text.

use serde_json::Value;
use whatsapp_rust::waproto::whatsapp as wa;

use wa::ai_rich_response_content_items_metadata::ai_rich_response_content_item_metadata::AiRichResponseContentItem as ContentItem;

/// WhatsApp's own limit for one text message.
const MAX_CHARS: usize = 65_536;
const FENCE: &str = "```";

/// The answer as text. `None` when this isn't a rich response, and an empty string when it is one
/// but has nothing to read yet (Meta AI is still "thinking").
pub fn text(base: &wa::Message) -> Option<String> {
    let rich = base.rich_response_message.as_option()?;
    let parts: Vec<String> = rich.submessages.iter().map(part_text).collect();
    let mut answer = join_parts(&parts, "\n\n");
    if answer.is_empty()
        && let Some(data) = rich.unified_response.as_option().and_then(|u| u.data.as_deref())
    {
        answer = unified_text(data);
    }
    Some(answer.chars().take(MAX_CHARS).collect())
}

fn part_text(part: &wa::AIRichResponseSubMessage) -> String {
    let mut out = Vec::new();
    if let Some(t) = part.message_text.as_deref() {
        out.push(to_whatsapp_marks(t));
    }
    if let Some(code) = part.code_metadata.as_option() {
        out.push(fenced(code.code_blocks.iter().filter_map(|b| b.code_content.as_deref())));
    }
    if let Some(table) = part.table_metadata.as_option() {
        out.push(to_whatsapp_marks(table.title.as_deref().unwrap_or("")));
        out.extend(table.rows.iter().map(|r| table_row(&r.items, r.is_heading.unwrap_or(false))));
    }
    if let Some(latex) = part.latex_metadata.as_option() {
        match latex.text.as_deref().filter(|t| !t.trim().is_empty()) {
            Some(t) => out.push(to_whatsapp_marks(t)),
            None => out.extend(latex.expressions.iter().filter_map(|e| e.latex_expression.clone())),
        }
    }
    if let Some(image) = part.image_metadata.as_option() {
        out.push(image.image_text.clone().unwrap_or_default());
        out.push(image.tap_link_url.clone().or_else(|| image_link(image.image_url.as_option())).unwrap_or_default());
    }
    if let Some(grid) = part.grid_image_metadata.as_option() {
        out.extend(grid.image_urls.iter().filter_map(|i| image_link(Some(i))));
    }
    if let Some(map) = part.map_metadata.as_option() {
        for place in &map.annotations {
            out.push(place.title.clone().unwrap_or_default());
            out.push(place.body.clone().unwrap_or_default());
        }
    }
    if let Some(items) = part.content_items_metadata.as_option() {
        for item in &items.items_metadata {
            if let Some(ContentItem::ReelItem(reel)) = item.ai_rich_response_content_item.as_ref() {
                out.push(reel.title.clone().unwrap_or_default());
                out.push(reel.video_url.clone().unwrap_or_default());
            }
        }
    }
    join_parts(&out, "\n")
}

fn image_link(image: Option<&wa::AIRichResponseImageURL>) -> Option<String> {
    let image = image?;
    [&image.source_url, &image.image_high_res_url, &image.image_preview_url]
        .into_iter()
        .flatten()
        .find(|u| !u.is_empty())
        .cloned()
}

/// Newer answers can carry everything as JSON instead: sections, each with one or more blocks.
fn unified_text(data: &[u8]) -> String {
    let Ok(root) = serde_json::from_slice::<Value>(data) else {
        return String::new();
    };
    let sections = root["sections"].as_array().map(Vec::as_slice).unwrap_or_default();
    let mut out = Vec::new();
    for view in sections.iter().map(|s| &s["view_model"]) {
        let several = view["primitives"].as_array().map(Vec::as_slice).unwrap_or_default();
        out.extend(several.iter().chain(view.get("primitive")).map(block_text));
    }
    join_parts(&out, "\n\n")
}

fn block_text(block: &Value) -> String {
    // "Searching the web…" and the like: progress, not part of the answer.
    if block.get("is_in_progress").is_some() {
        return String::new();
    }
    if let Some(blocks) = block["code_blocks"].as_array() {
        return fenced(blocks.iter().filter_map(|b| b["content"].as_str()));
    }
    if let Some(rows) = block["rows"].as_array() {
        let rows: Vec<String> = rows
            .iter()
            .map(|r| {
                let cells = r["cells"].as_array().map(Vec::as_slice).unwrap_or_default();
                let cells: Vec<String> =
                    cells.iter().map(|c| c.as_str().unwrap_or("").to_string()).collect();
                table_row(&cells, r["is_header"].as_bool().unwrap_or(false))
            })
            .collect();
        return join_parts(&rows, "\n");
    }
    for formula in [&block["item"]["latex_expression"], &block["latex_expression"]] {
        if let Some(f) = formula.as_str().filter(|f| !f.is_empty()) {
            return f.to_string();
        }
    }
    if let Some(t) = block["text"].as_str() {
        return to_whatsapp_marks(&fill_placeholders(t, &block["inline_entities"]));
    }
    block["title"].as_str().unwrap_or("").to_string()
}

/// Links and sources sit in the text as `{{KEY}}label{{/KEY}}`, with the address listed next to
/// it. Keeps the label and adds the address when there is one.
fn fill_placeholders(text: &str, entities: &Value) -> String {
    let entities = entities.as_array().map(Vec::as_slice).unwrap_or_default();
    let mut out = String::with_capacity(text.len());
    let mut rest = text;
    while let Some(start) = rest.find("{{") {
        let (before, tail) = rest.split_at(start);
        out.push_str(before);
        let filled = tail[2..].split_once("}}").and_then(|(key, body)| {
            let (label, after) = body.split_once(&format!("{{{{/{key}}}}}"))?;
            let url = entities
                .iter()
                .find(|e| e["key"] == key)
                .and_then(|e| e["metadata"]["url"].as_str());
            Some((labelled_link(label, url.unwrap_or("")), after))
        });
        match filled {
            Some((link, after)) => {
                out.push_str(&link);
                rest = after;
            }
            None => {
                out.push_str("{{");
                rest = &tail[2..];
            }
        }
    }
    out + rest
}

fn labelled_link(label: &str, url: &str) -> String {
    match (label.trim(), url.trim()) {
        (label, "") => label.to_string(),
        ("", url) => url.to_string(),
        (label, url) if label == url => url.to_string(),
        (label, url) => format!("{label} ({url})"),
    }
}

fn table_row(cells: &[String], heading: bool) -> String {
    let row = cells.iter().map(|c| c.trim()).collect::<Vec<_>>().join(" | ");
    if row.trim_matches([' ', '|']).is_empty() {
        String::new()
    } else if heading {
        format!("*{}*", row.replace('*', ""))
    } else {
        to_whatsapp_marks(&row)
    }
}

/// One code block. It comes in coloured pieces that belong right after each other.
fn fenced<'a>(pieces: impl Iterator<Item = &'a str>) -> String {
    let code: String = pieces.collect();
    if code.trim().is_empty() { String::new() } else { format!("{FENCE}{}{FENCE}", code.trim_matches('\n')) }
}

/// Markdown to WhatsApp's marks: bold, strikethrough, headings and links. Code is left as it is.
fn to_whatsapp_marks(markdown: &str) -> String {
    let mut out = Vec::new();
    let mut code: Option<Vec<&str>> = None;
    for line in markdown.lines() {
        match (line.trim_start().starts_with(FENCE) && line.matches(FENCE).count() == 1, code.take()) {
            // The opening line may name the language, which WhatsApp would show as code.
            (true, None) => code = Some(Vec::new()),
            (true, Some(lines)) => out.push(fenced(std::iter::once(lines.join("\n").as_str()))),
            (false, Some(mut lines)) => {
                lines.push(line);
                code = Some(lines);
            }
            (false, None) => out.push(line_marks(line)),
        }
    }
    // Still being written: the closing marks haven't arrived yet.
    if let Some(lines) = code {
        out.push(fenced(std::iter::once(lines.join("\n").as_str())));
    }
    out.join("\n").trim().to_string()
}

fn line_marks(line: &str) -> String {
    if line.contains(FENCE) {
        return line.to_string();
    }
    let level = line.bytes().take_while(|b| *b == b'#').count();
    if (1..=6).contains(&level)
        && let Some(title) = line[level..].strip_prefix(' ')
    {
        return format!("*{}*", links_as_text(title).replace('*', "").trim());
    }
    links_as_text(line).replace("***", "*").replace("**", "*").replace("~~", "~")
}

/// `[label](https://…)` to `label (https://…)`.
fn links_as_text(line: &str) -> String {
    let mut out = String::with_capacity(line.len());
    let mut rest = line;
    while let Some(open) = rest.find('[') {
        let link = rest[open + 1..].split_once("](").and_then(|(label, tail)| {
            let (url, after) = tail.split_once(')')?;
            let is_link = !label.contains(['[', ']']) && url.starts_with("http") && !url.contains(' ');
            is_link.then_some((label, url, after))
        });
        match link {
            Some((label, url, after)) => {
                out.push_str(&rest[..open]);
                out.push_str(&labelled_link(label, url));
                rest = after;
            }
            None => {
                out.push_str(&rest[..=open]);
                rest = &rest[open + 1..];
            }
        }
    }
    out + rest
}

fn join_parts(parts: &[String], separator: &str) -> String {
    parts
        .iter()
        .map(|p| p.trim_matches('\n'))
        .filter(|p| !p.trim().is_empty())
        .collect::<Vec<_>>()
        .join(separator)
}

#[cfg(test)]
mod tests {
    use super::*;
    use whatsapp_rust::waproto::protobuf::MessageField;
    use wa::ai_rich_response_code_metadata::AIRichResponseCodeBlock;
    use wa::ai_rich_response_table_metadata::AIRichResponseTableRow;

    fn answer(parts: Vec<wa::AIRichResponseSubMessage>) -> wa::Message {
        let mut rich = wa::AIRichResponseMessage::default();
        rich.submessages = parts;
        message(rich)
    }

    fn message(rich: wa::AIRichResponseMessage) -> wa::Message {
        let mut msg = wa::Message::default();
        msg.rich_response_message = MessageField::some(rich);
        msg
    }

    fn text_part(text: &str) -> wa::AIRichResponseSubMessage {
        let mut part = wa::AIRichResponseSubMessage::default();
        part.message_text = Some(text.into());
        part
    }

    fn unified(json: &str) -> wa::Message {
        let mut data = wa::AIRichResponseUnifiedResponse::default();
        data.data = Some(json.as_bytes().to_vec());
        let mut rich = wa::AIRichResponseMessage::default();
        rich.unified_response = MessageField::some(data);
        message(rich)
    }

    #[test]
    fn an_ordinary_message_is_left_alone() {
        let mut msg = wa::Message::default();
        msg.conversation = Some("hi".into());
        assert_eq!(text(&msg), None);
    }

    #[test]
    fn text_code_and_tables_become_one_text() {
        let mut code = wa::AIRichResponseCodeMetadata::default();
        code.code_blocks = ["let ", "x = 1;\n"]
            .map(|piece| {
                let mut block = AIRichResponseCodeBlock::default();
                block.code_content = Some(piece.into());
                block
            })
            .to_vec();
        let mut code_part = wa::AIRichResponseSubMessage::default();
        code_part.code_metadata = MessageField::some(code);

        let row = |cells: [&str; 2], heading| {
            let mut row = AIRichResponseTableRow::default();
            row.items = cells.map(String::from).to_vec();
            row.is_heading = Some(heading);
            row
        };
        let mut table = wa::AIRichResponseTableMetadata::default();
        table.rows = vec![row(["City", "People"], true), row(["Lahore", "13M"], false)];
        let mut table_part = wa::AIRichResponseSubMessage::default();
        table_part.table_metadata = MessageField::some(table);

        let msg = answer(vec![text_part("Here **you** go:"), code_part, table_part]);
        assert_eq!(
            text(&msg).as_deref(),
            Some("Here *you* go:\n\n```let x = 1;```\n\n*City | People*\nLahore | 13M")
        );
    }

    #[test]
    fn markdown_uses_whatsapps_marks_but_code_stays_as_it_is() {
        let markdown = "## **Setup**\nSee [the docs](https://example.com/a) and ~~this~~\n```rust\nlet a = **b;\n```\n* one [x]";
        assert_eq!(
            to_whatsapp_marks(markdown),
            "*Setup*\nSee the docs (https://example.com/a) and ~this~\n```let a = **b;```\n* one [x]"
        );
    }

    #[test]
    fn an_unfinished_answer_is_still_readable() {
        assert_eq!(to_whatsapp_marks("Try this:\n```python\nprint(1)"), "Try this:\n```print(1)```");
        assert_eq!(fill_placeholders("a {{IE_0}}b", &Value::Null), "a {{IE_0}}b");
    }

    #[test]
    fn reads_the_json_form_and_skips_progress_notes() {
        let msg = unified(
            r#"{"sections":[
                {"view_model":{"primitive":{"title":"Searching the web","is_in_progress":true}}},
                {"view_model":{"primitive":{"text":"From {{IE_0}}Example{{/IE_0}}.","inline_entities":[
                    {"key":"IE_0","metadata":{"url":"https://example.com"}}]}}},
                {"view_model":{"primitives":[
                    {"code_blocks":[{"content":"ls"}]},
                    {"rows":[{"cells":["a","b"]}]},
                    {"item":{"latex_expression":"x^2"}}]}}]}"#,
        );
        assert_eq!(
            text(&msg).as_deref(),
            Some("From Example (https://example.com).\n\n```ls```\n\na | b\n\nx^2")
        );
    }

    #[test]
    fn an_answer_with_nothing_to_read_yet_is_empty() {
        assert_eq!(text(&answer(vec![])).as_deref(), Some(""));
        assert_eq!(text(&unified("not json")).as_deref(), Some(""));
        assert_eq!(text(&unified(r#"{"sections":[{"view_model":null}]}"#)).as_deref(), Some(""));
    }
}
