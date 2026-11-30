package com.galeria.android

import android.app.WallpaperManager
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Intent
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.text.format.Formatter
import java.util.concurrent.Executors

/**
 * The rest of the options for the media selected in an album, in the selection's Menu panel:
 * everything the viewer offers for one media, and what makes sense for several at once.
 */
private val selectionWork = Executors.newSingleThreadExecutor()

internal fun AlbumMediaActivity.extraSelectionActions(): List<BrowseAction> = listOf(
    BrowseAction("separate", R.drawable.ic_unjoin, getString(R.string.action_separate)) {
        SecurityGate.requireFileOperation(this) { separateSelected() }
    },
    BrowseAction("copy_to", R.drawable.ic_copy, getString(R.string.msg_copy_to)) { askCopySelected() },
    BrowseAction("rotate", R.drawable.ic_rotate, getString(R.string.action_rotate)) {
        SecurityGate.requireFileOperation(this) { rotateSelected() }
    },
    BrowseAction("properties", R.drawable.ic_information, getString(R.string.action_properties)) { showSelectedProperties() },
    BrowseAction("rename", R.drawable.ic_text, getString(R.string.action_rename)) {
        SecurityGate.requireFileOperation(this) { askRenameSelected() }
    },
    BrowseAction("hide", R.drawable.ic_eye_off, getString(R.string.msg_hide)) {
        SecurityGate.requireFileOperation(this) { confirmHideSelected() }
    },
    BrowseAction("shortcut", R.drawable.ic_shortcut, getString(R.string.action_create_shortcut)) { createShortcutForSelected() },
    BrowseAction("open_with", R.drawable.ic_open_with, getString(R.string.viewer_menu_open_with)) { openSelectedWith() },
    BrowseAction("set_as", R.drawable.ic_set_as, getString(R.string.viewer_menu_set_as)) { setSelectedAs() },
    BrowseAction("resize", R.drawable.ic_resize, getString(R.string.viewer_menu_resize)) { editSelected(ImageEditActivity.MODE_CUSTOM) },
    BrowseAction("edit", R.drawable.ic_edit, getString(R.string.action_edit)) { editSelected(null) },
    BrowseAction("fix_date", R.drawable.ic_calendar, getString(R.string.action_fix_date)) {
        SecurityGate.requireFileOperation(this) { fixSelectedDates() }
    },
    BrowseAction("select_all", R.drawable.ic_select_all, getString(R.string.action_select_all)) { selectAllMedia() }
)

/** Options that act on one media only explain it instead of guessing which one. */
private fun AlbumMediaActivity.single(): MediaItem? {
    val selected = adapter.selectedItems()
    if (selected.size != 1) {
        Ui.toast(this, getString(R.string.selection_single_only))
        return null
    }
    return selected.single()
}

internal fun AlbumMediaActivity.separateSelected() {
    val videos = adapter.selectedItems().filter { it.isVideo() }
    if (videos.isEmpty()) {
        Ui.toast(this, getString(R.string.separate_none))
        return
    }
    splitHost.start(videos.map { it.uri })
    exitSelectionMode()
}

internal fun AlbumMediaActivity.askCopySelected() {
    val selected = adapter.selectedItems()
    if (selected.isEmpty()) return
    val exposedKeys = intent.getStringArrayListExtra(AlbumTargetRules.EXTRA_EXPOSED_ALBUM_KEYS)?.toList()
    val hiddenKeys = prefs.getStringSet(GalleryPreferences.HIDDEN_FOLDER_KEYS, emptySet()).orEmpty()
    selectionCoordinator.loadMoveTargets(exposedKeys, hiddenKeys, albumKey,
        exposedKeys != null && shouldIncludeHiddenFilesystem()) { targets ->
        if (isFinishing || !moreButton.isAttachedToWindow) return@loadMoveTargets
        Ui.showAlbumTargets(moreButton, getString(R.string.msg_copy_to), targets,
            onNewFolder = {
                FolderCreationMenu(this, forMove = true) { folder ->
                    if (!isFinishing) copySelected(selected, MediaActions.newFolderTarget(folder))
                }.show()
            }
        ) { album -> copySelected(selected, album) }
    }
}

private fun AlbumMediaActivity.copySelected(selected: List<MediaItem>, destination: AlbumItem) {
    if (operations.busy) return
    val folder = destination.path.ifBlank { destination.name }
    operations.run({ selected.count { MediaActions.copyToFolder(this, it, folder) == MediaActions.RESULT_DONE } }) { copied ->
        if (copied == 0) {
            Ui.toast(this, getString(R.string.msg_operation_failed))
            return@run
        }
        Ui.toast(this, getString(R.string.selection_copied, copied))
        MediaStoreRepository.invalidateCache()
        GalleryCatalogStore.markCatalogDirty(applicationContext)
        exitSelectionMode()
    }
}

internal fun AlbumMediaActivity.rotateSelected() {
    val images = adapter.selectedItems().filter { it.isImage() }
    if (images.isEmpty()) {
        Ui.toast(this, getString(R.string.msg_images_only))
        return
    }
    if (operations.busy) return
    operations.run({
        images.count { item ->
            ImageRotation.supportsInPlace(item) && runCatching {
                ImageRotation.clockwise(applicationContext, item)
                MediaContentRevision.changed(applicationContext, item.uri)
            }.isSuccess
        }
    }) { rotated ->
        MediaStoreRepository.invalidateCache()
        GalleryCatalogStore.markCatalogDirty(applicationContext)
        Ui.toast(this, if (rotated == 0) getString(R.string.image_rotate_error) else getString(R.string.selection_rotated, rotated))
        adapter.refreshChangedThumbnails()
        exitSelectionMode()
    }
}

internal fun AlbumMediaActivity.showSelectedProperties() {
    val selected = adapter.selectedItems()
    if (selected.isEmpty()) return
    if (selected.size == 1) {
        val item = selected.single()
        val repository = DetailMetadataRepository(applicationContext)
        val formatter = DetailMetadataFormatter(
            fileSizeFormatter = { bytes -> Formatter.formatFileSize(this, bytes) },
            dateAddedFormatter = { seconds -> DateTimeDisplay.format(this, seconds * 1000L) },
            durationFormatter = { ms ->
                val seconds = (ms / 1000L).coerceAtLeast(0L)
                String.format(java.util.Locale.US, "%02d:%02d", seconds / 60L, seconds % 60L)
            },
            label = { MetadataLabels.translate(this, it) }
        )
        selectionWork.execute {
            val size = repository.resolveMediaSize(item.uri, item.size)
            val sections = if (item.isVideo()) formatter.videoSections(DetailMediaMetadata(name = item.name, mimeType = item.mimeType, relativePath = item.relativePath, dateAddedSeconds = item.dateAdded), repository.readVideo(item.uri, item.duration), size)
                else formatter.imageSections(DetailMediaMetadata(name = item.name, mimeType = item.mimeType, relativePath = item.relativePath, dateAddedSeconds = item.dateAdded), repository.readImage(item.uri), size)
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                Ui.showMetadataDialog(this, getString(if (item.isVideo()) R.string.msg_video_info else R.string.msg_image_info), sections)
            }
        }
        return
    }
    val photos = selected.count { it.isImage() }
    val videos = selected.count { it.isVideo() }
    val total = selected.sumOf { it.size.coerceAtLeast(0L) }
    Ui.showMessageDialog(this, getString(R.string.action_properties),
        getString(R.string.selection_properties_summary, selected.size, photos, videos, Formatter.formatFileSize(this, total)))
}

internal fun AlbumMediaActivity.askRenameSelected() {
    val item = single() ?: return
    Ui.showTextInputDialog(this, title = getString(R.string.action_rename), hint = getString(R.string.msg_file_name),
        positiveText = getString(R.string.msg_rename), initialValue = item.name) { requested ->
        val newName = ViewerMenuRules.normalizedRename(requested, item.name)
        when {
            newName == null -> Ui.toast(this, getString(R.string.msg_invalid_name))
            newName == item.name -> Unit
            else -> renameSelected(item, newName)
        }
    }
}

private fun AlbumMediaActivity.renameSelected(item: MediaItem, newName: String) {
    if (operations.busy) return
    operations.run({
        runCatching {
            contentResolver.update(item.uri, android.content.ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, newName)
            }, null, null) > 0
        }.getOrDefault(false)
    }) { renamed ->
        if (renamed) {
            Ui.toast(this, getString(R.string.msg_image_renamed))
            MediaStoreRepository.invalidateCache()
            GalleryCatalogStore.markCatalogDirty(applicationContext)
            exitSelectionMode()
            loadMedia(true)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            // Files of other apps need Android's yes; the name is asked again afterwards.
            MediaActions.requestWrite(this, item.uri, AlbumMediaActivity.REQ_RENAME_WRITE)
            pendingSelectionRename = item to newName
        } else {
            Ui.toast(this, getString(R.string.msg_rename_failed))
        }
    }
}

internal fun AlbumMediaActivity.onSelectionRenameWrite(granted: Boolean) {
    val (item, name) = pendingSelectionRename ?: return
    pendingSelectionRename = null
    if (!granted) {
        Ui.toast(this, getString(R.string.msg_rename_cancelled))
        return
    }
    val renamed = runCatching {
        contentResolver.update(item.uri, android.content.ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
        }, null, null) > 0
    }.getOrDefault(false)
    Ui.toast(this, getString(if (renamed) R.string.msg_image_renamed else R.string.msg_rename_failed))
    if (renamed) {
        MediaStoreRepository.invalidateCache()
        GalleryCatalogStore.markCatalogDirty(applicationContext)
        exitSelectionMode()
        loadMedia(true)
    }
}

internal fun AlbumMediaActivity.confirmHideSelected() {
    val selected = adapter.selectedItems()
    if (selected.isEmpty()) return
    Ui.showConfirmationDialog(this, getString(R.string.msg_hide_file_title), getString(R.string.msg_hide_file_message),
        getString(R.string.msg_hide)) { hideSelected(selected) }
}

private fun AlbumMediaActivity.hideSelected(selected: List<MediaItem>) {
    if (operations.busy) return
    operations.run({
        selected.filter { item ->
            val copy = MediaActions.copyToHidden(this, item) ?: return@filter false
            val done = MediaActions.deleteDirect(this, item.uri)
            if (!done) copy.delete()
            done
        }
    }) { hidden ->
        if (hidden.isEmpty()) {
            requestFileManagementAccess()
            return@run
        }
        completedRemovalUris.addAll(hidden.map { MediaIdentityRules.canonicalKey(it.uri.toString()) })
        adapter.removeCompletedItems(hidden.map { it.uri.toString() })
        MediaStoreRepository.invalidateCache()
        GalleryCatalogStore.markCatalogDirty(applicationContext)
        updateEmptyState()
        Ui.toast(this, getString(R.string.selection_hidden, hidden.size))
        exitSelectionMode()
        finishIfAlbumEmpty()
    }
}

internal fun AlbumMediaActivity.createShortcutForSelected() {
    val item = single() ?: return
    // The compat helper also covers Android 6 to 7.1, where launchers take shortcuts by broadcast.
    if (!ShortcutManagerCompat.isRequestPinShortcutSupported(this)) {
        Ui.toast(this, getString(R.string.shortcut_failed))
        return
    }
    val open = ViewerLaunch.internal(this, Intent(this, DetailActivity::class.java).apply {
        action = Intent.ACTION_VIEW
        putExtra("uri", item.uri.toString())
        putExtra("mime", item.mimeType)
        putExtra("name", item.name)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
    })
    val shortcut = ShortcutInfoCompat.Builder(this, "media-${MediaIdentityRules.canonicalKey(item.uri.toString()).hashCode()}")
        .setShortLabel(item.name.substringBeforeLast('.').take(24).ifBlank { item.name.take(24) })
        .setLongLabel(item.name)
        .setIcon(IconCompat.createWithResource(this, applicationInfo.icon))
        .setIntent(open)
        .build()
    val requested = runCatching { ShortcutManagerCompat.requestPinShortcut(this, shortcut, null) }.getOrDefault(false)
    if (!requested) Ui.toast(this, getString(R.string.shortcut_failed)) else exitSelectionMode()
}

internal fun AlbumMediaActivity.openSelectedWith() {
    val item = single() ?: return
    val open = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(item.uri, item.mimeType.ifEmpty { if (item.isVideo()) "video/*" else "image/*" })
        clipData = ClipData.newRawUri(item.name, item.uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    try {
        startActivity(Intent.createChooser(open, getString(if (item.isVideo()) R.string.msg_open_video_with else R.string.msg_open_image_with)))
    } catch (_: ActivityNotFoundException) {
        Ui.toast(this, getString(R.string.msg_no_compatible_app))
    }
}

/** Wallpaper, contact photo or anything else an app accepts, through Android's own chooser. */
internal fun AlbumMediaActivity.setSelectedAs() {
    val item = single() ?: return
    if (!item.isImage()) {
        Ui.toast(this, getString(R.string.msg_images_only))
        return
    }
    val attach = Intent(Intent.ACTION_ATTACH_DATA).apply {
        setDataAndType(item.uri, item.mimeType.ifEmpty { "image/*" })
        putExtra("mimeType", item.mimeType)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    try {
        startActivity(Intent.createChooser(attach, getString(R.string.viewer_menu_set_as)))
    } catch (_: ActivityNotFoundException) {
        runCatching { WallpaperManager.getInstance(this).getCropAndSetWallpaperIntent(item.uri) }.getOrNull()
            ?.let(::startActivity) ?: Ui.toast(this, getString(R.string.msg_no_compatible_app))
    }
}

/** [mode] opens the photo editor in that mode; null picks the editor of the media's kind. */
internal fun AlbumMediaActivity.editSelected(mode: String?) {
    val item = single() ?: return
    if (item.isVideo()) {
        if (mode != null) {
            Ui.toast(this, getString(R.string.msg_images_only))
            return
        }
        startActivity(MediaJoinActivity.intent(this, listOf(item)))
    } else {
        startActivity(Intent(this, ImageEditActivity::class.java).apply {
            putExtra("uri", item.uri.toString())
            putExtra("name", item.name)
            putExtra("mime", item.mimeType)
            putExtra(ImageEditActivity.EXTRA_MODE, mode ?: ImageEditActivity.MODE_CUSTOM)
        })
    }
    exitSelectionMode()
}

internal fun AlbumMediaActivity.fixSelectedDates() {
    val selected = adapter.selectedItems()
    if (selected.isEmpty() || operations.busy) return
    operations.run({ selected.count { runCatching { MediaDateFixer.fix(applicationContext, it) }.getOrNull() != null } }) { fixed ->
        if (fixed == 0) {
            Ui.toast(this, getString(R.string.fix_date_none))
            return@run
        }
        MediaStoreRepository.invalidateCache()
        GalleryCatalogStore.markCatalogDirty(applicationContext)
        Ui.toast(this, getString(R.string.fix_date_done, fixed))
        exitSelectionMode()
        loadMedia(true)
    }
}

internal fun AlbumMediaActivity.selectAllMedia() {
    if (!adapter.allVisibleSelected()) toggleSelectAllMedia()
}

