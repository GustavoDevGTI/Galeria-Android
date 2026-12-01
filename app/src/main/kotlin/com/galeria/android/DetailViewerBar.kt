package com.galeria.android

import android.content.Context

/**
 * The viewer's bottom bar works like the other screens: four shortcuts the user picks and a fixed
 * "Menu" whose icon panel holds everything that used to be behind the three dots. Photos, videos
 * and the Trash keep separate layouts, since they offer different options.
 */
internal object ViewerBarLayout {
    val photoBar = listOf("edit", "information", "share", "delete")
    val photoOrder = photoBar + listOf(
        "rename", "open_with", "copy_to", "move_to", "hide", "set_as", "rotate", "export_pdf", "resize",
        "show_on_map", "presentation"
    )
    val videoBar = listOf("sound", "cinema", "share", "delete")
    val videoOrder = videoBar + listOf(
        "edit", "separate", "open_with", "copy_to", "move_to", "hide", "information", "audio_track",
        "subtitles", "loop"
    )
    val trashBar = listOf("restore", "delete")
    val trashOrder = trashBar + listOf("information", "open_with")

    /** Which layout a media uses. */
    fun screen(isVideo: Boolean, inTrash: Boolean): String = when {
        inTrash -> "viewer_trash"
        isVideo -> "viewer_video"
        else -> "viewer_photo"
    }
}

internal fun DetailActivity.viewerBarScreen(): String =
    ViewerBarLayout.screen(currentItem().isVideo(), sourceAlbumKey == VirtualAlbumRules.TRASH_KEY)

internal fun DetailActivity.viewerBarStore(screen: String = viewerBarScreen()): BrowseLayoutStore {
    val prefs = getSharedPreferences(Ui.PREFS, Context.MODE_PRIVATE)
    return when (screen) {
        "viewer_trash" -> BrowseLayoutStore(prefs, screen, ViewerBarLayout.trashBar, ViewerBarLayout.trashOrder)
        "viewer_video" -> BrowseLayoutStore(prefs, screen, ViewerBarLayout.videoBar, ViewerBarLayout.videoOrder)
        else -> BrowseLayoutStore(prefs, screen, ViewerBarLayout.photoBar, ViewerBarLayout.photoOrder)
    }
}

/** Shows the shortcuts of the current media's layout, skipping options it does not offer now. */
internal fun DetailActivity.refreshViewerBar() {
    if (!viewerBarReady() || isFinishing || isDestroyed) return
    val screen = viewerBarScreen()
    if (screen != viewerPanelScreen) {
        viewerPanel?.dismiss()
        viewerPanel = null
        viewerPanelScreen = screen
    }
    val actions = viewerBarActions().associateBy { it.id }
    actionsBar.setActions(viewerBarStore(screen).load().bar.mapNotNull(actions::get),
        BrowseAction("menu", R.drawable.ic_menu, getString(R.string.action_menu), getString(R.string.action_viewer_menu)) {
            openViewerPanel()
        })
    viewerPanel?.refresh()
}

internal fun DetailActivity.openViewerPanel() {
    val screen = viewerBarScreen()
    val panel = viewerPanels.getOrPut(screen) {
        BrowseActionPanel(this, actionsBar, viewerBarStore(screen), ::viewerBarActions) { refreshViewerBar() }
    }
    viewerPanel = panel
    viewerPanelScreen = screen
    panel.toggle()
}
