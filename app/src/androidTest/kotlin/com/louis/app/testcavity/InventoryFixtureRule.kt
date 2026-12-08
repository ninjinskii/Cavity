package com.louis.app.testcavity

import com.louis.app.cavity.model.County
import com.louis.app.cavity.model.Wine
import com.louis.app.cavity.model.WineColor
import kotlinx.coroutines.runBlocking
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement

class InventoryFixtureRule(private val seedWine: Boolean) : TestRule {
    var countyId: Long = 0
        private set
    var wineId: Long = 0
        private set

    override fun apply(base: Statement, description: Description): Statement {
        return object : Statement() {
            override fun evaluate() {
                seedDatabase()
                base.evaluate()
            }
        }
    }

    private fun seedDatabase() {
        val database = TestDatabase.instance
        database.clearAllTables()

        runBlocking {
            countyId = database.countyDao().insertCounty(
                County(name = COUNTY_NAME, prefOrder = 0)
            )

            if (seedWine) {
                wineId = database.wineDao().insertWine(
                    Wine(
                        name = SEEDED_WINE_NAME,
                        naming = SEEDED_WINE_NAMING,
                        color = WineColor.RED,
                        cuvee = SEEDED_WINE_CUVEE,
                        isOrganic = 0,
                        imgPath = "",
                        countyId = countyId
                    )
                )
            }
        }
    }

    companion object {
        const val COUNTY_NAME = "Région Inventaire UI"
        const val SEEDED_WINE_NAME = "Vin pour bouteille UI"
        const val SEEDED_WINE_NAMING = "Côtes-du-Rhône"
        const val SEEDED_WINE_CUVEE = "Fixture"
    }
}
