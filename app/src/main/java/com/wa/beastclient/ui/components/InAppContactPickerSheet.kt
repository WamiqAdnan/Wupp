package com.wa.beastclient.ui.components

import com.wa.beastclient.core.i18n.appString

import android.Manifest
import android.content.pm.PackageManager
import android.provider.ContactsContract
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import com.wa.beastclient.ui.icons.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.wa.beastclient.data.db.ChatEntity
import com.wa.beastclient.data.db.ContactEntity
import com.wa.beastclient.core.service.WaRealtimeService
import com.wa.beastclient.domain.contacts.ContactDirectory
import com.wa.beastclient.ui.theme.WaColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.wa.beastclient.ui.theme.WuppTextSize
import com.wa.beastclient.ui.theme.WuppRadius
import androidx.compose.ui.res.stringResource
import com.wa.beastclient.R

data class InAppContactItem(
    val displayName: String,
    val phoneNumber: String,
    val phoneTypeLabel: String = appString(R.string.in_app_contact_picker_mobile),
    val jid: String = "",
    val avatarPath: String? = null,
    val allPhones: List<Pair<String, String>> = emptyList(),
    /** Unsaved WhatsApp contact (e.g. a group member): only listed when it matches a search. */
    val searchOnly: Boolean = false
)

/** Same person, same key: last 10 digits of the number, so +92 300… and 0300… match. */
private fun contactDedupKey(phone: String, fallback: String): String {
    val digits = phone.filter { it.isDigit() }
    return if (digits.length >= 7) digits.takeLast(10) else fallback
}

private fun looksLikeNumber(name: String): Boolean = ContactDirectory.looksLikeNumber(name)

/**
 * Loads contacts directly within Wupp without opening the external OS Contacts app.
 * Aggregates in-app synced contacts, 1:1 chats, and local phonebook contacts (if permission granted).
 */
@Composable
fun InAppContactPickerSheet(
    colors: WaColors,
    contacts: List<ContactEntity>,
    chats: List<ChatEntity>,
    ownJid: String,
    onRequestPermission: () -> Unit = {},
    onDismiss: () -> Unit,
    onContactSelected: (SharedContactPreview) -> Unit
) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    var allItems by remember { mutableStateOf<List<InAppContactItem>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }

    val hasReadContacts = remember {
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
    }

    LaunchedEffect(contacts, chats, ownJid, hasReadContacts) {
        val list = withContext(Dispatchers.IO) {
            val byKey = LinkedHashMap<String, InAppContactItem>()

            // 1. WhatsApp contacts and 1:1 chats, merged per person.
            // The contacts table holds everyone Wupp has seen, including every member of every
            // group, so it can run to thousands of unnamed numbers. ContactDirectory joins each
            // person's hidden-number (@lid) and phone records, so a saved name and the number end
            // up on one entry. People you know (saved, or a real chat) are listed up front; anyone
            // else stays reachable through search. Entries without a phone number are skipped:
            // a contact card needs one.
            val people = ContactDirectory.build(
                contacts = contacts,
                chats = chats,
                ownJid = ownJid,
                lidToPn = HashMap(WaRealtimeService.persistedLidToPn)
            )
            for (person in people) {
                val phone = person.phone
                if (phone.isBlank()) continue
                val label = if (person.hasChat && !person.isSaved) "Chat" else "WhatsApp"
                byKey[contactDedupKey(phone, person.jid)] = InAppContactItem(
                    displayName = person.name.ifBlank { phone },
                    phoneNumber = phone,
                    phoneTypeLabel = label,
                    jid = person.phoneJid.orEmpty(),
                    avatarPath = person.avatarPath,
                    allPhones = listOf(phone to label),
                    searchOnly = !person.isKnown
                )
            }

            // 3. Device phonebook (if permission granted)
            if (hasReadContacts) {
                runCatching {
                    val projection = arrayOf(
                        ContactsContract.CommonDataKinds.Phone.NUMBER,
                        ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY,
                        ContactsContract.CommonDataKinds.Phone.TYPE,
                        ContactsContract.CommonDataKinds.Phone.LABEL,
                        ContactsContract.CommonDataKinds.Phone.CONTACT_ID
                    )
                    context.contentResolver.query(
                        ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                        projection,
                        null,
                        null,
                        ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY + " ASC"
                    )?.use { cursor ->
                        val numIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                        val nameIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY)
                        val typeIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.TYPE)
                        val labelIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.LABEL)

                        while (cursor.moveToNext()) {
                            val num = if (numIdx >= 0) cursor.getString(numIdx).orEmpty().trim() else ""
                            val name = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty().trim() else ""
                            if (num.isBlank() && name.isBlank()) continue

                            val typeVal = if (typeIdx >= 0) cursor.getInt(typeIdx) else ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE
                            val customLabel = if (labelIdx >= 0) cursor.getString(labelIdx) else null
                            val label = ContactsContract.CommonDataKinds.Phone.getTypeLabel(
                                context.resources,
                                typeVal,
                                customLabel
                            ).toString()

                            val key = contactDedupKey(num, name)
                            val existing = byKey[key]

                            if (existing != null) {
                                val currentPhones = existing.allPhones.toMutableList()
                                if (num.isNotBlank() && currentPhones.none { it.first == num }) {
                                    currentPhones.add(num to label)
                                }
                                val effectiveName = if (name.isNotBlank() && looksLikeNumber(existing.displayName)) {
                                    name
                                } else {
                                    existing.displayName
                                }
                                byKey[key] = existing.copy(
                                    displayName = effectiveName,
                                    phoneNumber = existing.phoneNumber.ifBlank { num },
                                    phoneTypeLabel = if (existing.phoneTypeLabel == "WhatsApp" || existing.phoneTypeLabel == "Chat") existing.phoneTypeLabel else label,
                                    allPhones = currentPhones,
                                    // In your phone's address book, so it's a real contact.
                                    searchOnly = false
                                )
                            } else {
                                byKey[key] = InAppContactItem(
                                    displayName = name.ifBlank { num },
                                    phoneNumber = num,
                                    phoneTypeLabel = label,
                                    allPhones = if (num.isNotBlank()) listOf(num to label) else emptyList()
                                )
                            }
                        }
                    }
                }
            }

            // Named people first, bare numbers after them.
            byKey.values.sortedWith(
                compareBy<InAppContactItem> { looksLikeNumber(it.displayName) }
                    .thenBy { it.displayName.lowercase() }
                    .thenBy { it.phoneNumber }
            )
        }
        allItems = list
        isLoading = false
    }

    val filteredContacts = remember(allItems, query) {
        val q = query.trim().lowercase()
        val qDigits = q.filter { it.isDigit() }
        if (q.isBlank()) {
            allItems.filter { !it.searchOnly }
        } else {
            allItems.filter { item ->
                item.displayName.lowercase().contains(q) ||
                    item.phoneNumber.contains(q) ||
                    (qDigits.length >= 3 && item.phoneNumber.filter { it.isDigit() }.contains(qDigits))
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.elevatedBar,
        shape = RoundedCornerShape(WuppRadius.XLarge),
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = stringResource(R.string.ui_contact_sharing_helper_share_contact),
                        color = colors.textPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = WuppTextSize.TitleLarge
                    )
                    Text(
                        text = if (isLoading) appString(R.string.in_app_contact_picker_loading_contacts) else appString(R.string.in_app_contact_picker_contacts, filteredContacts.size),
                        color = colors.textSecondary,
                        fontSize = WuppTextSize.Label
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = appString(R.string.common_close),
                        tint = colors.textSecondary
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Search field
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = {
                        Text(
                            text = stringResource(R.string.ui_in_app_contact_picker_search_name_or_number),
                            color = colors.textSecondary.copy(alpha = 0.7f),
                            fontSize = WuppTextSize.Body
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = colors.textSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = appString(R.string.ui_home_clear_search),
                                    tint = colors.textSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = colors.textPrimary,
                        unfocusedTextColor = colors.textPrimary,
                        focusedBorderColor = colors.accentGreen,
                        unfocusedBorderColor = colors.textSecondary.copy(alpha = 0.25f),
                        cursorColor = colors.accentGreen,
                        focusedContainerColor = colors.appSurface,
                        unfocusedContainerColor = colors.appSurface
                    ),
                    shape = RoundedCornerShape(WuppRadius.Medium),
                    modifier = Modifier.fillMaxWidth()
                )

                // Optional permission prompt banner if READ_CONTACTS is missing
                if (!hasReadContacts) {
                    Surface(
                        shape = RoundedCornerShape(WuppRadius.Medium),
                        color = colors.accentGreen.copy(alpha = 0.1f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onRequestPermission() }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.ui_in_app_contact_picker_tap_to_include_phonebook_contacts),
                                color = colors.accentGreen,
                                fontSize = WuppTextSize.Label,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                // Contact list
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 340.dp)
                ) {
                    if (filteredContacts.isEmpty() && !isLoading) {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 32.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (query.isBlank()) appString(R.string.in_app_contact_picker_no_contacts_found) else appString(R.string.in_app_contact_picker_no_matching_contacts),
                                    color = colors.textSecondary,
                                    fontSize = WuppTextSize.Body
                                )
                            }
                        }
                    }

                    itemsIndexed(
                        items = filteredContacts,
                        key = { index, item -> "${item.jid}_${item.displayName}_${item.phoneNumber}_$index" }
                    ) { _, item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(WuppRadius.Medium))
                                .clickable {
                                    val phones = if (item.allPhones.isNotEmpty()) {
                                        item.allPhones
                                    } else if (item.phoneNumber.isNotBlank()) {
                                        listOf(item.phoneNumber to item.phoneTypeLabel)
                                    } else {
                                        emptyList()
                                    }
                                    val vcard = ContactSharingHelper.buildVCard(
                                        displayName = item.displayName,
                                        phones = phones
                                    )
                                    onContactSelected(
                                        SharedContactPreview(
                                            displayName = item.displayName,
                                            phoneNumber = item.phoneNumber,
                                            phoneTypeLabel = item.phoneTypeLabel,
                                            allPhones = phones,
                                            vcardText = vcard
                                        )
                                    )
                                }
                                .padding(horizontal = 4.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Avatar circle
                            Surface(
                                shape = CircleShape,
                                color = colors.accentGreen.copy(alpha = 0.16f),
                                modifier = Modifier.size(40.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    val initial = item.displayName.firstOrNull { it.isLetter() }
                                    if (initial != null) {
                                        Text(
                                            text = initial.uppercase(),
                                            color = colors.accentGreen,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = WuppTextSize.Title
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Rounded.Person,
                                            contentDescription = null,
                                            tint = colors.accentGreen,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                }
                            }

                            Spacer(Modifier.width(12.dp))

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.displayName,
                                    color = colors.textPrimary,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = WuppTextSize.BodyLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val subtitle = if (item.phoneNumber.isNotBlank()) {
                                    if (item.phoneTypeLabel.isNotBlank()) {
                                        "${item.phoneNumber} · ${item.phoneTypeLabel}"
                                    } else {
                                        item.phoneNumber
                                    }
                                } else {
                                    item.phoneTypeLabel
                                }
                                Text(
                                    text = subtitle,
                                    color = colors.textSecondary,
                                    fontSize = WuppTextSize.Label,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                shape = RoundedCornerShape(WuppRadius.Medium)
            ) {
                Text(text = stringResource(R.string.common_cancel), color = colors.textSecondary)
            }
        }
    )
}
