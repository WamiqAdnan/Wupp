package com.wa.beastclient.data.db

import android.database.Cursor
import android.os.CancellationSignal
import android.os.SystemClock
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.SupportSQLiteQuery
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import com.wa.beastclient.core.perf.PerfDiagnosticsTracker
import com.wa.beastclient.core.perf.PerfTrace

/**
 * Wraps Android's [FrameworkSQLiteOpenHelperFactory] to record slow SQLite queries (>= 5 ms)
 * into [PerfDiagnosticsTracker] (A1.8) and emit Perfetto `wupp:db_query` sections (A1.6).
 */
internal class TimingSupportSQLiteOpenHelperFactory(
    private val delegate: SupportSQLiteOpenHelper.Factory = FrameworkSQLiteOpenHelperFactory()
) : SupportSQLiteOpenHelper.Factory {

    override fun create(configuration: SupportSQLiteOpenHelper.Configuration): SupportSQLiteOpenHelper =
        TimingSupportSQLiteOpenHelper(delegate.create(configuration))
}

private class TimingSupportSQLiteOpenHelper(
    private val delegate: SupportSQLiteOpenHelper
) : SupportSQLiteOpenHelper by delegate {

    override val writableDatabase: SupportSQLiteDatabase
        get() = TimingSupportSQLiteDatabase(delegate.writableDatabase)

    override val readableDatabase: SupportSQLiteDatabase
        get() = TimingSupportSQLiteDatabase(delegate.readableDatabase)
}

private class TimingSupportSQLiteDatabase(
    private val delegate: SupportSQLiteDatabase
) : SupportSQLiteDatabase by delegate {

    override fun query(query: String): Cursor = timed(query) { delegate.query(query) }

    override fun query(query: String, bindArgs: Array<out Any?>): Cursor =
        timed(query) { delegate.query(query, bindArgs) }

    override fun query(query: SupportSQLiteQuery): Cursor =
        timed(query.sql) { delegate.query(query) }

    override fun query(query: SupportSQLiteQuery, cancellationSignal: CancellationSignal?): Cursor =
        timed(query.sql) { delegate.query(query, cancellationSignal) }

    override fun execSQL(sql: String) = timed(sql) { delegate.execSQL(sql) }

    override fun execSQL(sql: String, bindArgs: Array<out Any?>) =
        timed(sql) { delegate.execSQL(sql, bindArgs) }

    private inline fun <T> timed(sql: String, block: () -> T): T {
        val start = SystemClock.elapsedRealtime()
        return PerfTrace.section("wupp:db_query") {
            try {
                block()
            } finally {
                val elapsed = SystemClock.elapsedRealtime() - start
                PerfDiagnosticsTracker.recordDbQuery(sql, elapsed)
            }
        }
    }
}
