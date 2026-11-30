package com.galeria.android

import android.net.Uri

/**
 * "Separar": gives back the media of a video joined by the app; the joined video goes to the Trash.
 * It starts at once, in the background, with only a progress bar that can be sent away.
 */
internal fun DetailActivity.separateCurrent() {
    val item = currentItem()
    if (!item.isVideo()) return
    splitHost.start(listOf(item.uri))
}

/** The joined videos taken apart leave the viewer, like a deleted media. */
internal fun DetailActivity.onSeparated(separated: List<Uri>) {
    separated.forEach { separableCache.remove(it.toString()) }
    val keys = separated.mapTo(HashSet()) { MediaIdentityRules.canonicalKey(it.toString()) }
    if (MediaIdentityRules.canonicalKey(currentItem().uri.toString()) in keys) removeDeletedItem()
}
