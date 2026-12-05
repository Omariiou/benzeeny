package fuel.app.ui

import android.app.Activity
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import fuel.app.Graph
import fuel.app.tracking.TripService
import fuel.app.tracking.TripSource

/**
 * Invisible screen behind the "بنزيني ⏯ مشوار" launcher icon. A SmartThings routine on the
 * SmartTag button opens it: one press starts a trip, the next press ends it.
 */
class TagToggleActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 27) setShowWhenLocked(true)
        Graph.init(this)
        val wasActive = TripService.active.value
        TripService.toggle(this, TripSource.TAG)
        Toast.makeText(this, if (wasActive) "بقفل المشوار" else "بدأ تسجيل المشوار", Toast.LENGTH_SHORT).show()
        finish()
    }
}
