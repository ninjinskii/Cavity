package com.louis.app.cavity.domain.repository

import android.app.Application
import com.louis.app.cavity.model.Wine
import com.louis.app.cavity.model.WineColor

class WineRepository private constructor(app: Application) : Repository(app) {
    companion object {
        @Volatile
        var instance: WineRepository? = null

        fun getInstance(app: Application) =
            instance ?: synchronized(this) {
                instance ?: WineRepository(app).also { instance = it }
            }
    }

    private val wineDao = database.wineDao()

    suspend fun insertWine(wine: Wine) = wineDao.insertWine(wine)

    suspend fun insertWines(wines: List<Wine>) = wineDao.insertWines(wines)

    suspend fun updateWine(wine: Wine) = wineDao.updateWine(wine)

    suspend fun hideWineById(wineId: Long) = wineDao.hideWineById(wineId)

    suspend fun deleteWine(wine: Wine) = wineDao.deleteWine(wine)

    suspend fun deleteWineById(wineId: Long) = wineDao.deleteWineById(wineId)

    fun getWineById(wineId: Long) = wineDao.getWineById(wineId)

    suspend fun getWineByIdNotLive(wineId: Long) = wineDao.getWineByIdNotLive(wineId)

    fun getWineByIdFlow(wineId: Long) = wineDao.getWineByIdFlow(wineId)

    suspend fun getAllWinesNotLive() = wineDao.getAllWinesNotLive()

    suspend fun getWineByAttributes(color: WineColor, isOrganic: Int, cuvee: String) =
        wineDao.getWineByAttributes(color, isOrganic, cuvee)

    fun getNamingsForCounty(countyId: Long) = wineDao.getNamingsForCounty(countyId)

    fun getWinesWithBottlesByCounty(countyId: Long) = wineDao.getWinesWithBottlesByCounty(countyId)

    fun getWinesWithBottlesByCountyFlow(countyId: Long, storageLocation: String?) =
        wineDao.getWinesWithBottlesByCountyFlow(countyId, storageLocation)

    suspend fun deleteAllWines() = wineDao.deleteAll()
}
