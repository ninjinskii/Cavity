package com.louis.app.cavity.domain.error

import android.app.Application
import android.content.Context
import androidx.annotation.VisibleForTesting
import com.louis.app.cavity.domain.repository.PrefsRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

object ErrorReporterFactory {
    @Volatile
    private var testReporter: ErrorReporter? = null

    fun create(context: Context): ErrorReporter {
        testReporter?.let { return it }

        val prefsRepository =
            PrefsRepository.getInstance(context.applicationContext as Application)

        val consentToErrorReports =
            runBlocking { prefsRepository.errorReportingConsent.first() }

        return if (consentToErrorReports) {
            SentryErrorReporter.getInstance(context)
        } else {
            LoggerErrorReporter()
        }
    }

    @VisibleForTesting(otherwise = VisibleForTesting.NONE)
    fun installForTesting(reporter: ErrorReporter) {
        testReporter = reporter
    }
}
