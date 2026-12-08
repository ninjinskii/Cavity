package com.louis.app.testcavity

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.runner.AndroidJUnitRunner
import com.louis.app.cavity.db.CavityDatabase
import com.louis.app.cavity.domain.error.ErrorReporterFactory
import com.louis.app.cavity.domain.error.LoggerErrorReporter

class CavityTestRunner : AndroidJUnitRunner() {
    override fun newApplication(
        classLoader: ClassLoader?,
        className: String?,
        context: Context?
    ): Application {
        val application = super.newApplication(classLoader, className, context)
        val database = Room.inMemoryDatabaseBuilder(
            application,
            CavityDatabase::class.java
        ).allowMainThreadQueries().build()

        TestDatabase.instance = database
        CavityDatabase.installInstanceForTesting(database)
        ErrorReporterFactory.installForTesting(LoggerErrorReporter())

        return application
    }
}

object TestDatabase {
    lateinit var instance: CavityDatabase
        internal set
}
