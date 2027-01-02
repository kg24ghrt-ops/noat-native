package dev.paperlab.noatnative

import android.content.Context
import android.view.View
import com.google.android.material.snackbar.Snackbar

/** Shows the gallery-save result as a Snackbar. */
fun showGallerySnackbar(context: Context, chrome: View, success: Boolean) {
    val msg = context.getString(if (success) R.string.gallery_saved else R.string.gallery_save_failed)
    Snackbar.make(chrome, msg, Snackbar.LENGTH_SHORT).show()
}

/** Forwards the gallery storage permission result to the saver. */
fun onGallerySavePermissionResult(gallerySaver: GallerySaver, granted: Boolean) {
    gallerySaver.onStoragePermissionResult(granted)
}
