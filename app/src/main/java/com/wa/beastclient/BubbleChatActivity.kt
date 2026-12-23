package com.wa.beastclient

/**
 * Dedicated activity host for Android 11+ Conversation Bubbles (`BubbleMetadata`).
 *
 * Declared in `AndroidManifest.xml` with `allowEmbedded="true"`, `documentLaunchMode="always"`,
 * and `resizeableActivity="true"` so floating chat bubbles can open independently without altering
 * [WuppActivity]'s `singleTop` launch mode in Recents.
 */
class BubbleChatActivity : WuppActivity()
