package fuel.app

import android.content.Context
import fuel.app.backup.Backup
import fuel.app.data.AlertState
import fuel.app.data.AppDatabase
import fuel.app.data.Repository
import fuel.app.data.Settings
import fuel.app.notify.AlertChecker

/** Hand-wired app singletons. */
object Graph {
    lateinit var settings: Settings; private set
    lateinit var repo: Repository; private set
    lateinit var alerts: AlertChecker; private set
    lateinit var backup: Backup; private set

    @Synchronized
    fun init(ctx: Context) {
        if (::repo.isInitialized) return
        val app = ctx.applicationContext
        settings = Settings(app)
        val db = AppDatabase.build(app)
        repo = Repository(db, settings)
        backup = Backup(db, settings)
        alerts = AlertChecker(app, repo, AlertState(app))
    }
}
