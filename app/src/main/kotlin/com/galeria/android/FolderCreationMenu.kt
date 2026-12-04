package com.galeria.android

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import java.io.File
import java.util.concurrent.Executors

/**
 * "Criar nova pasta": one centred window in the app's dialog style: the name first, then where it goes
 * (the storage only when there is a card, the path with a step back and the folders inside it) and
 * Cancelar/Criar. Opened from "Mover" it only offers the internal storage, where moves go.
 */
class FolderCreationMenu(
    private val activity: Activity,
    private val forMove: Boolean = false,
    private val onFolderCreated: (File) -> Unit = {}
) {
    private var creating = false
    private data class StorageLocation(val label: String, val root: File, val removable: Boolean)

    fun show() {
        folderWorker.execute {
            val locations = storageLocations()
            activity.runOnUiThread {
                if (!activity.isFinishing && !activity.isDestroyed && locations.isNotEmpty()) showWindow(locations)
            }
        }
    }

    private fun showWindow(locations: List<StorageLocation>) {
        lateinit var dialog: AlertDialog
        var location = locations.first()
        // From "Mover" it starts in Pictures, the usual home for new albums.
        var currentDirectory = if (forMove) {
            File(location.root, Environment.DIRECTORY_PICTURES).takeIf { it.isDirectory } ?: location.root
        } else location.root
        var requestVersion = 0
        val folders = ArrayList<File>()
        lateinit var refresh: () -> Unit

        val body = Ui.themedDialogBody(activity, activity.getString(R.string.action_create_folder), null)

        // 1. The name comes first: it is what the window is for.
        val input = EditText(activity).apply {
            setSingleLine(true)
            hint = activity.getString(R.string.folder_name)
            textSize = 16f
            setTextColor(Ui.menuText(activity))
            setHintTextColor((Ui.menuText(activity) and 0x00FFFFFF) or 0x99000000.toInt())
            background = Ui.rounded(Ui.menuOptionSurface(activity), 14, activity)
            setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_folder_add, 0, 0, 0)
            compoundDrawablePadding = dp(10)
            compoundDrawableTintList = ColorStateList.valueOf(Ui.menuText(activity))
            setPadding(dp(14), 0, dp(14), 0)
            tag = "folder_creation_name"
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_DONE
        }
        body.addView(input, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52)).apply {
            marginStart = dp(14)
            marginEnd = dp(14)
            bottomMargin = dp(14)
        })

        // 2. Where it goes: one line, starting at the storage, with a step back.
        body.addView(TextView(activity).apply {
            text = activity.getString(R.string.folder_save_in)
            textSize = 12f
            setTypeface(Typeface.DEFAULT, Typeface.BOLD)
            setTextColor(Ui.menuText(activity))
            alpha = 0.7f
            setPadding(dp(18), 0, dp(18), dp(4))
        }, matchWrap())

        // The storage choice appears only when there is a card to choose.
        val chips = ArrayList<Pair<StorageLocation, TextView>>()
        fun styleChips() {
            chips.forEach { (chipLocation, chip) ->
                val selected = chipLocation == location
                chip.setTypeface(Typeface.DEFAULT, if (selected) Typeface.BOLD else Typeface.NORMAL)
                chip.background = ripple(if (selected) Ui.menuHighlightSurface(activity) else Color.TRANSPARENT, 18)
                chip.isSelected = selected
            }
        }
        if (locations.size > 1) {
            val storageRow = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                background = Ui.rounded(Ui.menuOptionSurface(activity), 20, activity)
                setPadding(dp(3), dp(3), dp(3), dp(3))
            }
            locations.forEach { chipLocation ->
                val chip = TextView(activity).apply {
                    text = chipLocation.label
                    textSize = 13f
                    gravity = Gravity.CENTER
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    setTextColor(Ui.menuText(activity))
                    isClickable = true
                    isFocusable = true
                    setOnClickListener {
                        if (location == chipLocation) return@setOnClickListener
                        location = chipLocation
                        currentDirectory = chipLocation.root
                        styleChips()
                        refresh()
                    }
                }
                chips.add(chipLocation to chip)
                storageRow.addView(chip, LinearLayout.LayoutParams(0, dp(34), 1f))
            }
            styleChips()
            body.addView(storageRow, matchWrap().apply {
                marginStart = dp(14)
                marginEnd = dp(14)
                bottomMargin = dp(6)
            })
        }

        val back = ImageView(activity).apply {
            setImageResource(R.drawable.ic_back)
            setColorFilter(Ui.menuText(activity))
            scaleType = ImageView.ScaleType.CENTER
            contentDescription = activity.getString(R.string.folder_previous)
            background = ripple(Color.TRANSPARENT, 18)
            tag = "folder_creation_up"
        }
        val path = TextView(activity).apply {
            textSize = 14f
            setTypeface(Typeface.DEFAULT, Typeface.BOLD)
            setTextColor(Ui.menuText(activity))
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.START
            setPadding(dp(4), 0, 0, 0)
            tag = "folder_creation_path"
        }
        body.addView(LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), 0, dp(14), dp(4))
            addView(back, LinearLayout.LayoutParams(dp(36), dp(36)))
            addView(path, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }, matchWrap())

        // 3. The folders inside, as plain rows on one soft surface; tapping one goes inside it.
        val adapter = object : BaseAdapter() {
            override fun getCount(): Int = folders.size
            override fun getItem(position: Int): File = folders[position]
            override fun getItemId(position: Int): Long = position.toLong()
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val row = (convertView as? LinearLayout) ?: folderRow()
                (row.getChildAt(1) as TextView).text = getItem(position).name
                return row
            }
        }
        val empty = TextView(activity).apply {
            text = activity.getString(R.string.folder_empty)
            textSize = 13f
            gravity = Gravity.CENTER
            setTextColor(Ui.menuText(activity))
            alpha = 0.6f
            visibility = View.GONE
        }
        val list = ListView(activity).apply {
            divider = null
            dividerHeight = 0
            cacheColorHint = Color.TRANSPARENT
            selector = android.graphics.drawable.ColorDrawable(Color.TRANSPARENT)
            setPadding(dp(4), dp(4), dp(4), dp(4))
            clipToPadding = false
            this.adapter = adapter
            tag = "folder_creation_list"
            setOnItemClickListener { _, _, position, _ ->
                currentDirectory = folders[position]
                refresh()
            }
        }
        val listBox = FrameLayout(activity).apply {
            background = Ui.rounded(Ui.menuOptionSurface(activity), 14, activity)
            clipToOutline = true
            addView(list, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            addView(empty, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        }
        body.addView(listBox, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(LIST_HEIGHT_DP)).apply {
            marginStart = dp(14)
            marginEnd = dp(14)
            bottomMargin = dp(6)
        })
        // While the name is typed the keyboard takes the lower half: the list gets shorter so
        // Cancelar and Criar stay in sight.
        input.setOnFocusChangeListener { _, focused ->
            listBox.layoutParams = (listBox.layoutParams as LinearLayout.LayoutParams).apply {
                height = dp(if (focused) LIST_HEIGHT_TYPING_DP else LIST_HEIGHT_DP)
            }
        }

        lateinit var confirm: () -> Unit
        body.addView(Ui.themedActionPair(
            activity,
            activity.getString(R.string.action_cancel),
            activity.getString(R.string.folder_create),
            onFirst = { dialog.dismiss() },
            onSecond = { confirm() }
        ))
        confirm = {
            // Android keeps media out of the storage root, so a destination for "Mover" needs a parent.
            if (forMove && !location.removable && sameFile(currentDirectory, location.root)) {
                Ui.toast(activity, activity.getString(R.string.folder_pick_parent))
            } else {
                createFolder(currentDirectory, input.text.toString()) { dialog.dismiss() }
            }
        }
        input.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_DONE) { confirm(); true } else false
        }

        refresh = {
            val directory = currentDirectory
            val atRoot = sameFile(directory, location.root)
            path.text = displayPath(location, directory)
            back.isEnabled = !atRoot
            back.alpha = if (atRoot) 0.3f else 1f
            val version = ++requestVersion
            val current = location
            folderWorker.execute {
                val next = visibleFolders(directory, current)
                activity.runOnUiThread {
                    if (version == requestVersion && dialog.isShowing && !activity.isFinishing && !activity.isDestroyed) {
                        folders.clear()
                        folders.addAll(next)
                        adapter.notifyDataSetChanged()
                        list.setSelection(0)
                        empty.visibility = if (next.isEmpty()) View.VISIBLE else View.GONE
                    }
                }
            }
        }
        back.setOnClickListener {
            currentDirectory = currentDirectory.parentFile?.takeIf { isInside(location.root, it) } ?: location.root
            refresh()
        }

        dialog = AlertDialog.Builder(activity).setView(body).create()
        dialog.setOnDismissListener { requestVersion++ }
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        // As tall as its content, like the other windows of the app.
        Ui.showCenteredPanel(dialog)
        refresh()
    }

    private fun folderRow(): LinearLayout = LinearLayout(activity).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = dp(46)
        background = ripple(Color.TRANSPARENT, 10)
        setPadding(dp(12), dp(2), dp(12), dp(2))
        addView(ImageView(activity).apply {
            setImageResource(R.drawable.ic_folder)
            setColorFilter(Ui.menuText(activity))
            alpha = 0.7f
        }, LinearLayout.LayoutParams(dp(22), dp(22)))
        addView(TextView(activity).apply {
            textSize = 15f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setTextColor(Ui.menuText(activity))
            setPadding(dp(14), 0, 0, 0)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        layoutParams = android.widget.AbsListView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    private fun createFolder(parent: File, rawName: String, onCreated: () -> Unit) {
        if (creating) return
        val name = MediaActions.cleanFolderName(rawName)
        if (name.isBlank()) {
            Ui.toast(activity, activity.getString(R.string.folder_invalid_name))
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !MediaActions.hasAllFilesAccess(activity)) {
            Ui.showConfirmationDialog(
                activity,
                activity.getString(R.string.access_full_title),
                activity.getString(R.string.folder_access_explanation),
                activity.getString(R.string.action_allow)
            ) { MediaActions.requestAllFilesAccess(activity) }
            return
        }
        val target = File(parent, name)
        creating = true
        folderWorker.execute {
            val result = runCatching { if (target.exists()) 0 else if (MediaActions.createFolder(activity, target)) 1 else -1 }.getOrDefault(-1)
            activity.runOnUiThread {
                creating = false
                if (!activity.isFinishing && !activity.isDestroyed) {
                    when (result) {
                        1 -> {
                            Ui.toast(activity, activity.getString(R.string.folder_created_at, displayParent(parent)))
                            onCreated()
                            onFolderCreated(target)
                        }
                        0 -> Ui.toast(activity, activity.getString(R.string.folder_exists_at_location))
                        else -> Ui.toast(activity, activity.getString(R.string.folder_create_at_location_failed))
                    }
                }
            }
        }
    }

    private fun storageLocations(): List<StorageLocation> {
        val locations = ArrayList<StorageLocation>()
        val knownPaths = HashSet<String>()
        val internal = Environment.getExternalStorageDirectory()
        addLocation(locations, knownPaths, activity.getString(R.string.album_internal_storage), internal, false)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val manager = activity.getSystemService(Context.STORAGE_SERVICE) as StorageManager
            var cardNumber = 0
            manager.storageVolumes.forEach { volume ->
                if (volume.isPrimary || (volume.state != Environment.MEDIA_MOUNTED && volume.state != Environment.MEDIA_MOUNTED_READ_ONLY)) {
                    return@forEach
                }
                val directory = volume.directory ?: return@forEach
                cardNumber++
                val label = if (cardNumber == 1) {
                    activity.getString(R.string.folder_sd_card)
                } else {
                    activity.getString(R.string.folder_sd_card_numbered, cardNumber)
                }
                addLocation(locations, knownPaths, label, directory, true)
            }
        } else {
            activity.getExternalFilesDirs(null).drop(1).forEachIndexed { index, appDirectory ->
                val root = storageRootFromAppDirectory(appDirectory) ?: return@forEachIndexed
                val label = if (index == 0) {
                    activity.getString(R.string.folder_sd_card)
                } else {
                    activity.getString(R.string.folder_sd_card_numbered, index + 1)
                }
                addLocation(locations, knownPaths, label, root, true)
            }
        }
        return locations
    }

    private fun addLocation(
        locations: MutableList<StorageLocation>,
        knownPaths: MutableSet<String>,
        label: String,
        root: File,
        removable: Boolean
    ) {
        val path = canonicalPath(root)
        if (knownPaths.add(path)) locations.add(StorageLocation(label, root, removable))
    }

    private fun visibleFolders(directory: File, location: StorageLocation): List<File> {
        val listed = runCatching {
            directory.listFiles()
                ?.filter { it.isDirectory && !it.isHidden && isInside(location.root, it) }
                ?.sortedWith { first, second -> first.name.compareTo(second.name, ignoreCase = true) }
        }.getOrNull()
        if (!listed.isNullOrEmpty()) return listed
        if (location.removable || !sameFile(directory, location.root)) return emptyList()
        return listOf(
            Environment.DIRECTORY_DCIM,
            Environment.DIRECTORY_DOWNLOADS,
            Environment.DIRECTORY_DOCUMENTS,
            Environment.DIRECTORY_MOVIES,
            Environment.DIRECTORY_MUSIC,
            Environment.DIRECTORY_PICTURES
        ).map { File(location.root, it) }.filter { it.exists() && it.isDirectory }
    }

    private fun storageRootFromAppDirectory(directory: File?): File? {
        if (directory == null) return null
        val normalized = directory.absolutePath.replace('\\', '/')
        val marker = normalized.indexOf("/Android/")
        return if (marker > 0) File(normalized.substring(0, marker)) else null
    }

    private fun displayPath(location: StorageLocation, directory: File): String {
        val root = canonicalPath(location.root).trimEnd(File.separatorChar)
        val current = canonicalPath(directory)
        val relative = current.removePrefix(root).trim(File.separatorChar)
        // The path starts at the storage it is on: "Armazenamento interno › DCIM".
        return if (relative.isBlank()) location.label else location.label + " › " + relative.replace(File.separator, " › ")
    }

    private fun displayParent(parent: File): String = parent.name.ifBlank { parent.absolutePath }

    private fun isInside(root: File, candidate: File): Boolean {
        val rootPath = canonicalPath(root).trimEnd(File.separatorChar)
        val candidatePath = canonicalPath(candidate)
        return candidatePath == rootPath || candidatePath.startsWith(rootPath + File.separator)
    }

    private fun sameFile(first: File, second: File): Boolean = canonicalPath(first) == canonicalPath(second)

    private fun canonicalPath(file: File): String = runCatching { file.canonicalPath }.getOrElse { file.absolutePath }

    private fun dp(value: Int): Int = Ui.dp(activity, value)

    private fun matchWrap() = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)


    private fun ripple(color: Int, radius: Int, border: Int? = null) = RippleDrawable(
        ColorStateList.valueOf((Ui.menuText(activity) and 0x00FFFFFF) or 0x22000000),
        if (border != null) Ui.rounded(color, radius, activity, border, 1) else Ui.rounded(color, radius, activity),
        Ui.rounded(Color.WHITE, radius, activity)
    )

    private companion object {
        val folderWorker = Executors.newSingleThreadExecutor()
        const val LIST_HEIGHT_DP = 240
        const val LIST_HEIGHT_TYPING_DP = 132
    }
}
