package com.svanamsofts.kiranichiti.database

import androidx.room.Entity
import androidx.room.ColumnInfo
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "bills", indices = [Index("status"), Index("createdAt")])
data class BillEntity(
    @PrimaryKey val id: String,
    val billNumber: String,
    val status: String,
    val shopName: String,
    val createdAt: Long,
    val updatedAt: Long,
    val discountPaise: Long,
    val adjustmentPaise: Long,
    val balanceDuePaise: Long,
)

@Entity(
    tableName = "bill_items",
    foreignKeys = [ForeignKey(entity = BillEntity::class, parentColumns = ["id"], childColumns = ["billId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("billId"), Index("lineId", unique = true)],
)
data class BillItemEntity(
    @PrimaryKey val storageId: String,
    val lineId: String,
    val billId: String,
    val originalSpokenText: String?,
    val displayName: String,
    val quantity: Long,
    val unit: String,
    val unitPricePaise: Long?,
    val priceStatus: String,
    val active: Boolean,
    val createdAt: Long,
    val updatedAt: Long,
    val position: Int = 0,
    val lineTotalPaise: Long? = null,
    @ColumnInfo(defaultValue = "'UNIT_RATE'") val priceBasis: String = "UNIT_RATE",
    @ColumnInfo(defaultValue = "'PER_SELECTED_UNIT'") val rateUnitBasis: String = "PER_SELECTED_UNIT",
)

@Entity(
    tableName = "payments",
    foreignKeys = [ForeignKey(entity = BillEntity::class, parentColumns = ["id"], childColumns = ["billId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("billId"), Index("createdAt")],
)
data class PaymentEntity(
    @PrimaryKey val id: String,
    val billId: String,
    val mode: String,
    val amountPaise: Long,
    val reference: String?,
    val createdAt: Long,
)

@Entity(
    tableName = "bill_history",
    foreignKeys = [ForeignKey(entity = BillEntity::class, parentColumns = ["id"], childColumns = ["billId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("billId"), Index("occurredAt")],
)
data class BillHistoryEntity(
    @PrimaryKey(autoGenerate = true) val eventId: Long = 0,
    val billId: String,
    val lineId: String?,
    val eventType: String,
    val details: String,
    val occurredAt: Long,
)

@Entity(tableName = "products", indices = [Index(value = ["name"])])
data class ProductEntity(
    @PrimaryKey val id: String,
    val name: String,
    val unit: String,
    val defaultRatePaise: Long,
    @ColumnInfo(defaultValue = "'PER_SELECTED_UNIT'") val defaultRateBasis: String = "PER_SELECTED_UNIT",
    val createdAt: Long,
    val updatedAt: Long,
)
