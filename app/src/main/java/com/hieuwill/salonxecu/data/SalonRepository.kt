package com.hieuwill.salonxecu.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import com.google.gson.Gson
import com.google.gson.GsonBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@Entity(tableName = "app_state_cache")
data class AppStateEntity(
    @PrimaryKey val id: String = "current",
    val jsonPayload: String
)

@Dao
interface AppStateDao {
    @Query("SELECT * FROM app_state_cache WHERE id = :id LIMIT 1")
    suspend fun getById(id: String = "current"): AppStateEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: AppStateEntity)
}

@Database(entities = [AppStateEntity::class], version = 1, exportSchema = false)
abstract class SalonDatabase : RoomDatabase() {
    abstract fun appStateDao(): AppStateDao
}

object Formatters {
    private val vnLocale = Locale("vi", "VN")
    private val dateFmt = DateTimeFormatter.ofPattern("dd/MM/yyyy")

    fun todayDDMMYYYY(): String = LocalDate.now().format(dateFmt)

    fun currentMonthKey(): String {
        val now = LocalDate.now()
        return String.format(Locale.US, "%04d-%02d", now.year, now.monthValue)
    }

    fun dateToMonthKey(dateStr: String): String {
        val parts = dateStr.trim().split("/")
        if (parts.size == 3) {
            val d = parts[0].toIntOrNull()
            val m = parts[1].toIntOrNull()
            val y = parts[2].toIntOrNull()
            if (d != null && m != null && y != null && m in 1..12 && d in 1..31) {
                return String.format(Locale.US, "%04d-%02d", y, m)
            }
        }
        return currentMonthKey()
    }

    fun monthKeyLabel(mk: String): String {
        val parts = mk.split("-")
        if (parts.size != 2) return mk
        val y = parts[0]
        val m = parts[1].toIntOrNull() ?: return mk
        return "tháng $m năm $y"
    }

    fun formatMoney(amount: Long): String {
        val nf = NumberFormat.getInstance(vnLocale)
        return "${nf.format(amount)} đ"
    }

    fun parseMoney(raw: String): Long {
        val cleaned = raw.replace(Regex("[^\\d-]"), "")
        return cleaned.toLongOrNull() ?: 0L
    }

    fun newId(prefix: String = "id"): String =
        "${prefix}_${System.currentTimeMillis().toString(36)}_${UUID.randomUUID().toString().take(5)}"
}

class SalonRepository(context: Context) {
    private val appContext = context.applicationContext
    private val gson: Gson = GsonBuilder().setPrettyPrinting().create()
    private val httpClient = OkHttpClient()
    private val db: SalonDatabase by lazy {
        Room.databaseBuilder(appContext, SalonDatabase::class.java, "SalonXeCuNative.db")
            .fallbackToDestructiveMigration()
            .build()
    }

    suspend fun loadState(): SalonAppState = withContext(Dispatchers.IO) {
        val entity = db.appStateDao().getById("current")
        val curMonth = Formatters.currentMonthKey()
        if (entity == null) {
            return@withContext SalonAppState(
                updatedAt = Instant.now().toString(),
                uiFilter = UiFilterState(
                    selectedMonth = curMonth,
                    opMonth = curMonth,
                    reportValue = curMonth
                )
            )
        }
        runCatching {
            val loaded = gson.fromJson(entity.jsonPayload, SalonAppState::class.java)
            loaded.copy(
                uiFilter = loaded.uiFilter.copy(
                    selectedMonth = loaded.uiFilter.selectedMonth.ifBlank { curMonth },
                    opMonth = loaded.uiFilter.opMonth.ifBlank { curMonth },
                    reportValue = loaded.uiFilter.reportValue.ifBlank { curMonth }
                )
            )
        }.getOrElse {
            SalonAppState(
                updatedAt = Instant.now().toString(),
                uiFilter = UiFilterState(
                    selectedMonth = curMonth,
                    opMonth = curMonth,
                    reportValue = curMonth
                )
            )
        }
    }

    suspend fun saveState(state: SalonAppState, touchTime: Boolean = true): SalonAppState =
        withContext(Dispatchers.IO) {
            val finalState = if (touchTime) {
                state.copy(updatedAt = Instant.now().toString())
            } else {
                state
            }
            db.appStateDao().upsert(
                AppStateEntity(id = "current", jsonPayload = gson.toJson(finalState))
            )
            finalState
        }

    fun exportJsonString(state: SalonAppState): String = gson.toJson(state)

    fun parseJsonString(jsonText: String): Result<SalonAppState> = runCatching {
        gson.fromJson(jsonText, SalonAppState::class.java)
            ?: throw IllegalArgumentException("Dữ liệu JSON rỗng")
    }

    fun buildXlsxBytes(state: SalonAppState): ByteArray {
        val vRows = mutableListOf<List<String>>().apply {
            add(
                listOf(
                    "Mã xe", "Tên xe", "Phiên bản", "Năm SX", "Biển số", "Màu sắc",
                    "Số khung", "Số máy", "Ngày nhập", "Giá mua vào", "Trạng thái",
                    "Ngày bán", "Giá bán", "Chi phí xe", "Lợi nhuận ròng",
                    "Chủ cũ", "SĐT chủ cũ", "Khách mua", "SĐT khách mua",
                    "Chung vốn", "Đối tác", "Vốn của mình", "Vốn đối tác", "Ghi chú"
                )
            )
            state.vehicles.forEach { v ->
                val s = SalonCalculator.settle(v)
                add(
                    listOf(
                        v.id, v.name, v.variant, v.year.toString(), v.plate, v.color,
                        v.vin, v.engineNo, v.importDate, v.buyPrice.toString(),
                        if (s.isSold) "Đã bán" else "Đang bán",
                        v.sellDate, v.sellPrice.toString(), s.totalExp.toString(),
                        s.netProfit.toString(), v.sellerName, v.sellerPhone,
                        v.buyerName, v.buyerPhone,
                        if (v.jv.enabled) "Có" else "Không",
                        v.jv.partnerName, s.myCapital.toString(), s.partnerCapital.toString(),
                        v.note
                    )
                )
            }
        }

        val opRows = mutableListOf<List<String>>().apply {
            add(listOf("Ngày chi", "Hạng mục", "Số tiền", "Nội dung"))
            state.opExpenses.forEach { e ->
                add(listOf(e.date, e.category, e.amount.toString(), e.note))
            }
        }

        val custRows = mutableListOf<List<String>>().apply {
            add(listOf("Ngày gọi", "Tên khách", "SĐT", "Địa chỉ", "Tình trạng", "Xe quan tâm", "Nhắc gọi lại", "Nội dung trao đổi"))
            state.customers.forEach { c ->
                val notesStr = if (c.notes.isNotEmpty()) {
                    c.notes.joinToString(" | ") { "[${it.time}] ${it.text}" }
                } else {
                    c.note
                }
                add(
                    listOf(
                        c.callDate, c.name, c.phone, c.address, c.status,
                        c.interestedVehicleName, c.reminderAt, notesStr
                    )
                )
            }
        }

        val entries = linkedMapOf(
            "[Content_Types].xml" to contentTypesXml(),
            "_rels/.rels" to relsXml(),
            "xl/workbook.xml" to workbookXml(),
            "xl/_rels/workbook.xml.rels" to workbookRelsXml(),
            "xl/styles.xml" to stylesXml(),
            "xl/worksheets/sheet1.xml" to sheetXml(vRows),
            "xl/worksheets/sheet2.xml" to sheetXml(opRows),
            "xl/worksheets/sheet3.xml" to sheetXml(custRows)
        )

        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            entries.forEach { (name, content) ->
                val bytes = content.toByteArray(Charsets.UTF_8)
                val entry = ZipEntry(name).apply {
                    crc = CRC32().apply { update(bytes) }.value
                    size = bytes.size.toLong()
                }
                zos.putNextEntry(entry)
                zos.write(bytes)
                zos.closeEntry()
            }
        }
        return baos.toByteArray()
    }

    suspend fun signInSupabase(
        supabaseUrl: String,
        anonKey: String,
        email: String,
        password: String,
        isSignUp: Boolean
    ): Result<CloudAuthState> = withContext(Dispatchers.IO) {
        runCatching {
            val baseUrl = supabaseUrl.trim().trimEnd('/')
            val endpoint = if (isSignUp) "$baseUrl/auth/v1/signup" else "$baseUrl/auth/v1/token?grant_type=password"
            val bodyJson = JSONObject()
                .put("email", email.trim())
                .put("password", password)
            val req = Request.Builder()
                .url(endpoint)
                .addHeader("apikey", anonKey.trim())
                .addHeader("Content-Type", "application/json")
                .post(bodyJson.toString().toRequestBody("application/json".toMediaType()))
                .build()

            httpClient.newCall(req).execute().use { resp ->
                val respStr = resp.body?.string().orEmpty()
                val json = JSONObject(respStr)
                if (!resp.isSuccessful) {
                    val errMsg = json.optString("msg").ifBlank {
                        json.optString("error_description").ifBlank { "Lỗi xác thực Supabase (${resp.code})" }
                    }
                    throw IllegalStateException(errMsg)
                }
                val sessionObj = json.optJSONObject("session") ?: json
                val userObj = sessionObj.optJSONObject("user") ?: json.optJSONObject("user")
                val accessToken = sessionObj.optString("access_token")
                val refreshToken = sessionObj.optString("refresh_token")
                val expiresAt = sessionObj.optLong("expires_at", 0L) * 1000L
                val resolvedEmail = userObj?.optString("email")?.ifBlank { email.trim() } ?: email.trim()
                val resolvedId = userObj?.optString("id").orEmpty()

                CloudAuthState(
                    supabaseUrl = baseUrl,
                    supabaseAnonKey = anonKey.trim(),
                    userEmail = resolvedEmail,
                    userId = resolvedId,
                    accessToken = accessToken,
                    refreshToken = refreshToken,
                    tokenExpiresAt = expiresAt,
                    syncStatus = if (accessToken.isNotBlank()) "online" else "offline",
                    lastError = ""
                )
            }
        }
    }

    suspend fun syncWithSupabase(state: SalonAppState): Result<SalonAppState> = withContext(Dispatchers.IO) {
        runCatching {
            val auth = state.cloudAuth
            val baseUrl = auth.supabaseUrl.trim().trimEnd('/')
            val key = auth.supabaseAnonKey.trim()
            val uidVal = auth.userId.orEmpty()
            val token = auth.accessToken
            if (baseUrl.isBlank() || key.isBlank() || uidVal.isBlank() || token.isBlank()) {
                throw IllegalStateException("Vui lòng đăng nhập tài khoản Supabase trước khi đồng bộ")
            }

            val getUrl = "$baseUrl/rest/v1/user_backups?user_id=eq.$uidVal&select=user_id,payload,updated_at&limit=1"
            val getReq = Request.Builder()
                .url(getUrl)
                .addHeader("apikey", key)
                .addHeader("Authorization", "Bearer $token")
                .get()
                .build()

            var remoteState: SalonAppState? = null
            httpClient.newCall(getReq).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IllegalStateException("Không đọc được dữ liệu đám mây (${resp.code})")
                }
                val arr = JSONArray(resp.body?.string().orEmpty())
                if (arr.length() > 0) {
                    val row = arr.getJSONObject(0)
                    val payloadObj = row.opt("payload")
                    val payloadStr = when (payloadObj) {
                        is JSONObject -> payloadObj.toString()
                        is String -> payloadObj
                        else -> ""
                    }
                    if (payloadStr.isNotBlank()) {
                        remoteState = gson.fromJson(payloadStr, SalonAppState::class.java)
                    }
                }
            }

            val localInstant = runCatching { Instant.parse(state.updatedAt) }.getOrNull()
            val remoteInstant = remoteState?.updatedAt?.let { runCatching { Instant.parse(it) }.getOrNull() }

            if (remoteState != null && remoteInstant != null && (localInstant == null || remoteInstant.isAfter(localInstant))) {
                return@withContext remoteState!!.copy(
                    cloudAuth = state.cloudAuth.copy(
                        lastSyncAt = Formatters.todayDDMMYYYY(),
                        syncStatus = "online",
                        lastError = ""
                    )
                )
            }

            val nowIso = Instant.now().toString()
            val stateToPush = state.copy(updatedAt = nowIso)
            val upsertBody = JSONObject()
                .put("user_id", uidVal)
                .put("payload", JSONObject(gson.toJson(stateToPush)))
                .put("updated_at", nowIso)

            val pushReq = Request.Builder()
                .url("$baseUrl/rest/v1/user_backups?on_conflict=user_id")
                .addHeader("apikey", key)
                .addHeader("Authorization", "Bearer $token")
                .addHeader("Content-Type", "application/json")
                .addHeader("Prefer", "resolution=merge-duplicates,return=minimal")
                .post(upsertBody.toString().toRequestBody("application/json".toMediaType()))
                .build()

            httpClient.newCall(pushReq).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IllegalStateException("Đẩy dữ liệu lên Supabase thất bại (${resp.code})")
                }
            }

            stateToPush.copy(
                cloudAuth = auth.copy(
                    lastSyncAt = Formatters.todayDDMMYYYY(),
                    syncStatus = "online",
                    lastError = ""
                )
            )
        }
    }

    private fun xmlEscape(v: String): String = v
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")

    private fun colName(index: Int): String {
        var idx = index
        val sb = StringBuilder()
        while (idx >= 0) {
            sb.append(('A'.code + (idx % 26)).toChar())
            idx = idx / 26 - 1
        }
        return sb.reverse().toString()
    }

    private fun sheetXml(rows: List<List<String>>): String {
        val sb = StringBuilder()
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\"><sheetData>")
        rows.forEachIndexed { rIdx, row ->
            val rNum = rIdx + 1
            sb.append("<row r=\"$rNum\">")
            row.forEachIndexed { cIdx, cell ->
                val ref = "${colName(cIdx)}$rNum"
                val numVal = cell.toLongOrNull()
                if (rIdx > 0 && numVal != null && cell.matches(Regex("-?\\d+"))) {
                    sb.append("<c r=\"$ref\"><v>$numVal</v></c>")
                } else {
                    sb.append("<c r=\"$ref\" t=\"inlineStr\"><is><t>${xmlEscape(cell)}</t></is></c>")
                }
            }
            sb.append("</row>")
        }
        sb.append("</sheetData></worksheet>")
        return sb.toString()
    }

    private fun contentTypesXml() = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\"><Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default Extension=\"xml\" ContentType=\"application/xml\"/><Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/><Override PartName=\"/xl/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml\"/><Override PartName=\"/xl/worksheets/sheet1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/><Override PartName=\"/xl/worksheets/sheet2.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/><Override PartName=\"/xl/worksheets/sheet3.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/></Types>"

    private fun relsXml() = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"xl/workbook.xml\"/></Relationships>"

    private fun workbookXml() = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\"><sheets><sheet name=\"Kho Xe\" sheetId=\"1\" r:id=\"rId1\"/><sheet name=\"Van Hanh\" sheetId=\"2\" r:id=\"rId2\"/><sheet name=\"Khach Hang\" sheetId=\"3\" r:id=\"rId3\"/></sheets></workbook>"

    private fun workbookRelsXml() = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet1.xml\"/><Relationship Id=\"rId2\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet2.xml\"/><Relationship Id=\"rId3\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet3.xml\"/><Relationship Id=\"rId4\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/></Relationships>"

    private fun stylesXml() = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><stylesheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\"><fonts count=\"1\"><font><sz val=\"11\"/><name val=\"Calibri\"/></font></fonts><fills count=\"1\"><fill><patternFill patternType=\"none\"/></fill></fills><borders count=\"1\"><border><left/><right/><top/><bottom/><diagonal/></border></borders><cellXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\"/></cellXfs></stylesheet>"
}
