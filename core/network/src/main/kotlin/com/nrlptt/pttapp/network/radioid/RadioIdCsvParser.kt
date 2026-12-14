package com.nrlptt.pttapp.network.radioid

import java.io.ByteArrayOutputStream
import java.util.Locale

object RadioIdCsvParser {
    fun parse(data: ByteArray): Map<Int, RadioIdRecord> {
        var columns = emptyMap<String, Int>()
        val records = linkedMapOf<Int, RadioIdRecord>()
        var header = true
        enumerateRows(data) { row ->
            if (header) {
                header = false
                columns = row.mapIndexed { index, field -> normalizeHeader(field) to index }.toMap()
                require(columns.column(ID_HEADERS) != null && columns.column(CALLSIGN_HEADERS) != null) {
                    "RadioID CSV 格式无效或没有有效记录"
                }
                return@enumerateRows
            }
            val idIndex = columns.column(ID_HEADERS) ?: return@enumerateRows
            val callsignIndex = columns.column(CALLSIGN_HEADERS) ?: return@enumerateRows
            val id = row.value(idIndex).toIntOrNull() ?: return@enumerateRows
            if (id !in 1..0xffffff) return@enumerateRows
            val firstName = row.value(columns.column(FIRST_NAME_HEADERS))
            val lastName = row.value(columns.column(LAST_NAME_HEADERS))
            val combinedName = listOf(firstName, lastName).filter(String::isNotEmpty).joinToString(" ")
            val nameIndex = columns.column(NAME_HEADERS)
            records[id] = RadioIdRecord(
                id = id,
                callsign = row.value(callsignIndex),
                name = if (nameIndex == null) combinedName else row.value(nameIndex),
                city = row.value(columns.column(CITY_HEADERS)),
                state = row.value(columns.column(STATE_HEADERS)),
                country = row.value(columns.column(COUNTRY_HEADERS)),
            )
        }
        require(records.isNotEmpty()) { "RadioID CSV 格式无效或没有有效记录" }
        return records
    }

    private fun normalizeHeader(header: String): String = header.trim().uppercase(Locale.ROOT)
        .filter(Char::isLetterOrDigit)

    private fun Map<String, Int>.column(names: List<String>): Int? = names.firstNotNullOfOrNull(this::get)
    private fun List<String>.value(index: Int?): String = index?.let { getOrNull(it) }?.trim().orEmpty()

    private fun enumerateRows(data: ByteArray, onRow: (List<String>) -> Unit) {
        var field = ByteArrayOutputStream()
        var row = mutableListOf<String>()
        var quoted = false
        var index = 0
        fun finishField() {
            row += field.toString(Charsets.UTF_8.name())
            field = ByteArrayOutputStream()
        }
        fun finishRow() {
            finishField()
            if (row.size > 1 || row.firstOrNull()?.isNotEmpty() == true) onRow(row)
            row = mutableListOf()
        }
        while (index < data.size) {
            val byte = data[index].toInt() and 0xff
            if (quoted) {
                if (byte == 0x22) {
                    val next = index + 1
                    if (next < data.size && data[next].toInt() and 0xff == 0x22) {
                        field.write(0x22)
                        index = next
                    } else quoted = false
                } else field.write(byte)
            } else if (byte == 0x22 && field.size() == 0) quoted = true
            else if (byte == 0x2c) finishField()
            else if (byte == 0x0d || byte == 0x0a) {
                if (byte == 0x0d && index + 1 < data.size && data[index + 1].toInt() and 0xff == 0x0a) index++
                finishRow()
            } else field.write(byte)
            index++
        }
        require(!quoted) { "RadioID CSV 格式无效或没有有效记录" }
        if (field.size() > 0 || row.isNotEmpty()) finishRow()
    }

    private val ID_HEADERS = listOf("RADIOID", "DMRID", "ID")
    private val CALLSIGN_HEADERS = listOf("CALLSIGN", "CALL", "CALLSIGN1")
    private val FIRST_NAME_HEADERS = listOf("FIRSTNAME", "FIRST")
    private val LAST_NAME_HEADERS = listOf("LASTNAME", "LAST", "SURNAME")
    private val NAME_HEADERS = listOf("NAME", "FULLNAME")
    private val CITY_HEADERS = listOf("CITY", "TOWN")
    private val STATE_HEADERS = listOf("STATE", "PROVINCE", "REGION")
    private val COUNTRY_HEADERS = listOf("COUNTRY", "COUNTRYNAME")
}
