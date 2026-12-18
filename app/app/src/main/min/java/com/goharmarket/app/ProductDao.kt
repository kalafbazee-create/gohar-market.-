package com.goharmarket.app

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface ProductDao {
    @Query("SELECT * FROM products ORDER BY name COLLATE NOCASE")
    fun observeAll(): Flow<List<Product>>

    @Query("SELECT * FROM products WHERE barcode = :barcode LIMIT 1")
    suspend fun find(barcode: String): Product?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun save(product: Product)

    @Delete
    suspend fun delete(product: Product)
}

@Database(entities = [Product::class], version = 1, exportSchema = false)
abstract class MarketDatabase : RoomDatabase() {
    abstract fun products(): ProductDao
    companion object {
        @Volatile private var INSTANCE: MarketDatabase? = null
        fun get(context: android.content.Context): MarketDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(context.applicationContext, MarketDatabase::class.java, "gohar-market.db").build().also { INSTANCE = it }
            }
    }
}
