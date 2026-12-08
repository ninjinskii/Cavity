package com.louis.app.cavity.db

import androidx.room.withTransaction
import com.louis.app.cavity.domain.TransactionRunner

class RoomTransactionRunner(private val database: CavityDatabase) : TransactionRunner {
    override suspend fun <T> runInTransaction(block: suspend () -> T): T =
        database.withTransaction(block)
}
