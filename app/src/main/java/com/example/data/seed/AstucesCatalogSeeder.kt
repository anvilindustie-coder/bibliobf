package com.example.data.seed

import com.example.data.local.AstuceDao
import com.example.data.model.AstuceEntity

object AstucesCatalogSeeder {

    fun getAllBuiltinAstuces(): List<AstuceEntity> {
        return buildCat1And2Astuces() + buildCat3And4Astuces() + buildCat5And6Astuces()
    }

    /**
     * Synchronise de façon idempotente les 36 astuces illustrées officielles dans Room,
     * en préservant le statut favori de l'élève ainsi que les astuces personnalisées ajoutées par l'admin.
     */
    suspend fun seedBuiltinAstuces(astuceDao: AstuceDao) {
        val existingById = astuceDao.getAllAstucesDirect().associateBy { it.id }
        val builtin = getAllBuiltinAstuces().map { item ->
            val prev = existingById[item.id]
            if (prev != null) {
                item.copy(isFavorite = prev.isFavorite)
            } else {
                item
            }
        }
        astuceDao.insertAstuces(builtin)
    }
}
