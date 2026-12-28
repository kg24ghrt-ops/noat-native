package dev.paperlab.noatnative

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    private lateinit var page: PageView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        page = PageView(this).apply {
            layoutParams = android.view.ViewGroup.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        setContentView(page)
    }

    override fun onStart() {
        super.onStart()
        // The page is loaded once in PageView.init, before the first draw.
        // Returning from the background must NOT reload from disk: that would
        // discard the undo/redo history and reset the page to the last saved
        // state, losing any unsaved work.
    }

    override fun onStop() {
        page.savePageIfDirty()
        page.cancelAutosave()
        super.onStop()
    }
}
