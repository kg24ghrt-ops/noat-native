package dev.paperlab.noatnative

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val screen = android.view.View(this).apply {
            setBackgroundColor(ContextCompat.getColor(this@MainActivity, R.color.off_white))
        }
        setContentView(screen)
    }
}
