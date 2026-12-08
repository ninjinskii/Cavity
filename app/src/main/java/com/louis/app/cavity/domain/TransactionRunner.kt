package com.louis.app.cavity.domain

interface TransactionRunner {
    suspend fun <T> runInTransaction(block: suspend () -> T): T
}
