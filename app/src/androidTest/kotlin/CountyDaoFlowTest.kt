import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.louis.app.cavity.db.CavityDatabase
import com.louis.app.cavity.model.County
import com.louis.app.cavity.model.Wine
import com.louis.app.cavity.model.WineColor
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CountyDaoFlowTest {
    private lateinit var database: CavityDatabase

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            CavityDatabase::class.java
        ).allowMainThreadQueries().build()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun nonEmptyCountiesAreEmittedWithoutStorageLocation() = runBlocking {
        val county = County(name = "Alsace", prefOrder = 0)
        val countyId = database.countyDao().insertCounty(county)
        database.wineDao().insertWine(
            Wine(
                name = "Domaine immelé",
                naming = "Riesling",
                color = WineColor.WHITE,
                cuvee = "",
                isOrganic = 0,
                imgPath = "",
                countyId = countyId
            )
        )

        val counties = database.countyDao().getNonEmptyCountiesFlow().first()

        assertEquals(listOf(county.copy(id = countyId)), counties)
    }

    @Test
    fun storageLocationFilterDoesNotHideAllWinesWhenNoLocationIsSelected() = runBlocking {
        val countyId = database.countyDao().insertCounty(County(name = "Alsace", prefOrder = 0))
        database.wineDao().insertWine(
            Wine(
                name = "Domaine immelé",
                naming = "Riesling",
                color = WineColor.WHITE,
                cuvee = "",
                isOrganic = 0,
                imgPath = "",
                countyId = countyId
            )
        )

        val counties = database.countyDao().getNonEmptyCountiesFlow(null).first()

        assertTrue(counties.any { it.id == countyId })
    }
}
