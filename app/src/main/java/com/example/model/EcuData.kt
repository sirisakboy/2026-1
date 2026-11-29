package com.example.model

data class DtcCode(
    val code: String,
    val title: String,
    val status: String, // "ACTIVE" or "PENDING"
    val severity: String, // "HIGH", "MEDIUM", "LOW"
    val description: String
)

data class LogEntry(
    val id: String,
    val time: String,
    val level: String, // "INFO", "WARN", "ERROR", "SUCCESS"
    val source: String, // "ECU_TUNER", "OBD_IFACE", "FLASH_ENG"
    val message: String
)

data class EcuFile(
    val id: String,
    val name: String,
    val sizeKb: Int,
    val lastModified: String,
    val checksum: String,
    val mapId: String,
    val description: String,
    val values: Array<FloatArray> // 8 rows (TPS 0-100) x 9 columns (RPM 1000-7000)
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false
        other as EcuFile
        if (id != other.id) return false
        if (name != other.name) return false
        return values.contentDeepEquals(other.values)
    }

    override fun hashCode(): Int {
        var result = id.hashCode()
        result = 31 * result + name.hashCode()
        result = 31 * result + values.contentDeepHashCode()
        return result
    }
}

data class EcuPlugin(
    val id: String,
    val name: String,
    val version: String,
    val author: String,
    val description: String,
    val isEnabled: Boolean = false,
    val category: String = "Tuning"
)
