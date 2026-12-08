package com.louis.app.cavity.domain.delegates

import com.louis.app.cavity.R
import com.louis.app.cavity.domain.TransactionRunner
import com.louis.app.cavity.domain.error.ErrorReporter
import com.louis.app.cavity.domain.repository.BottleRepository
import com.louis.app.cavity.domain.repository.WineRepository
import com.louis.app.cavity.model.Wine
import com.louis.app.cavity.util.toBoolean
import kotlinx.coroutines.CancellationException

interface RemoveWineUseCase {
    suspend operator fun invoke(wine: Wine?): UseCaseResult
    suspend fun deleteWine(wine: Wine?): UseCaseResult
}

class RemoveWine(
    private val wineRepository: WineRepository,
    private val bottleRepository: BottleRepository,
    private val transactions: TransactionRunner,
    private val errorReporter: ErrorReporter
) : RemoveWineUseCase {

    /**
     * Remove the wine if no associated consumed bottle are bound to it.
     * Otherwise just mark it as hidden and remove its unconsumed bottles,
     * so it doesn't show on home screen
     */
    override suspend operator fun invoke(wine: Wine?): UseCaseResult {
        if (wine == null) {
            errorReporter.captureMessage("Trying to remove a null wine")
            return UseCaseResult.Fail()
        }

        try {
            transactions.runInTransaction {
                val bottles = bottleRepository.getBottlesForWineNotLive(wine.id)
                val (consumed, stock) = bottles.partition { it.consumed.toBoolean() }

                bottleRepository.deleteBottles(stock)

                if (consumed.isNotEmpty()) {
                    wineRepository.hideWineById(wine.id)
                } else {
                    wineRepository.deleteWineById(wine.id)
                }
            }

            return UseCaseResult.Success(R.string.wine_deleted)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            errorReporter.captureException(e)
            return UseCaseResult.Fail()
        }
    }

    /**
     * Delete the wine and all child objects. Will also delete linked bottles, drunk or not.
     */
    override suspend fun deleteWine(wine: Wine?): UseCaseResult {
        if (wine == null) {
            errorReporter.captureMessage("Trying to remove a null wine")
            return UseCaseResult.Fail()
        }

        try {
            wineRepository.deleteWine(wine)
            return UseCaseResult.Success(R.string.wine_deleted)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            errorReporter.captureException(e)
            return UseCaseResult.Fail()
        }
    }
}
