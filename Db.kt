package com.medicalshop.pos

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun today(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
fun money(v: Double): String = "৳" + String.format(Locale.US, "%,.2f", v)
fun plain(v: Double): String = String.format(Locale.US, "%.2f", v)
fun num(v: Double): String =
    if (v == Math.rint(v) && Math.abs(v) < 1e9) v.toLong().toString() else String.format(Locale.US, "%.2f", v)

fun String.d(): Double = this.trim().toDoubleOrNull() ?: 0.0

fun shiftMonth(m: String, delta: Int): String {
    val y = m.substring(0, 4).toInt()
    val mo = m.substring(5, 7).toInt()
    val total = y * 12 + (mo - 1) + delta
    return String.format(Locale.US, "%04d-%02d", total / 12, total % 12 + 1)
}

data class Product(
    val sku: String, val category: String, val name: String,
    val opening: Double, val cost: Double, val price: Double,
    val reorder: Double, val stock: Double
)

data class CartLine(
    val sku: String, val name: String, val qty: Double,
    val price: Double, val cost: Double, val stock: Double
)

data class SaleItem(
    val sku: String, val name: String, val qty: Double,
    val price: Double, val cost: Double, val lineTotal: Double
)

data class SaleRec(
    val id: Long, val date: String, val invoice: String, val customer: String,
    val payment: String, val subtotal: Double, val discount: Double,
    val received: Double, val total: Double, val cogs: Double, val profit: Double,
    val items: List<SaleItem>
) {
    val due: Double get() = if (total > received) total - received else 0.0
}

data class PurchaseRec(
    val id: Long, val date: String, val invoice: String, val sku: String, val name: String,
    val qty: Double, val cost: Double, val supplier: String, val status: String
)

data class ExpenseRec(
    val id: Long, val date: String, val category: String, val description: String,
    val amount: Double, val paidBy: String, val notes: String
)

data class Stats(
    val sales: Double, val purchases: Double, val cogs: Double, val gross: Double,
    val expenses: Double, val bills: Int, val cashIn: Double, val purchasesPaid: Double
) {
    val net: Double get() = gross - expenses
    val cash: Double get() = cashIn - purchasesPaid - expenses
}

private const val STOCK =
    "(p.opening + COALESCE((SELECT SUM(x.qty) FROM purchases x WHERE x.sku=p.sku),0)" +
            " - COALESCE((SELECT SUM(s.qty) FROM sale_items s WHERE s.sku=p.sku),0))"
private const val PRODUCT_SELECT =
    "SELECT p.sku,p.category,p.name,p.opening,p.cost,p.price,p.reorder,$STOCK AS stock FROM products p"
private const val SALE_COLS = "id,date,invoice,customer,payment,subtotal,discount,received,total,cogs,profit"

private fun Cursor.str(i: Int): String = if (isNull(i)) "" else getString(i)
private fun Cursor.toProduct() = Product(
    getString(0), str(1), getString(2), getDouble(3), getDouble(4), getDouble(5), getDouble(6), getDouble(7)
)

private fun Cursor.toSale(items: List<SaleItem> = emptyList()) = SaleRec(
    getLong(0), str(1), str(2), str(3), str(4), getDouble(5), getDouble(6),
    getDouble(7), getDouble(8), getDouble(9), getDouble(10), items
)

fun parseCsvLine(line: String): List<String> {
    val out = mutableListOf<String>()
    val sb = StringBuilder()
    var q = false
    var i = 0
    while (i < line.length) {
        val ch = line[i]
        if (q) {
            if (ch == '"') {
                if (i + 1 < line.length && line[i + 1] == '"') {
                    sb.append('"'); i++
                } else {
                    q = false
                }
            } else {
                sb.append(ch)
            }
        } else {
            if (ch == '"') {
                q = true
            } else if (ch == ',') {
                out.add(sb.toString()); sb.setLength(0)
            } else {
                sb.append(ch)
            }
        }
        i++
    }
    out.add(sb.toString())
    return out.map { it.trim() }
}

fun csvCell(s: String): String =
    if (s.contains(',') || s.contains('"') || s.contains('\n')) "\"" + s.replace("\"", "\"\"") + "\"" else s

class PosDb(ctx: Context) : SQLiteOpenHelper(ctx, "zara_pos.db", null, 2) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE products(id INTEGER PRIMARY KEY AUTOINCREMENT, sku TEXT UNIQUE NOT NULL, category TEXT, name TEXT NOT NULL, opening REAL NOT NULL DEFAULT 0, cost REAL NOT NULL DEFAULT 0, price REAL NOT NULL DEFAULT 0, reorder REAL NOT NULL DEFAULT 0)")
        db.execSQL("CREATE TABLE purchases(id INTEGER PRIMARY KEY AUTOINCREMENT, date TEXT, invoice TEXT, sku TEXT, qty REAL, unit_cost REAL, supplier TEXT, payment_status TEXT)")
        db.execSQL("CREATE TABLE sales(id INTEGER PRIMARY KEY AUTOINCREMENT, date TEXT, invoice TEXT, customer TEXT, payment TEXT, subtotal REAL, discount REAL, received REAL, total REAL, cogs REAL, profit REAL)")
        db.execSQL("CREATE TABLE sale_items(id INTEGER PRIMARY KEY AUTOINCREMENT, sale_id INTEGER, sku TEXT, name TEXT, qty REAL, unit_price REAL, unit_cost REAL, line_total REAL)")
        db.execSQL("CREATE TABLE expenses(id INTEGER PRIMARY KEY AUTOINCREMENT, date TEXT, category TEXT, description TEXT, amount REAL, paid_by TEXT, notes TEXT)")
        db.execSQL("CREATE TABLE settings(k TEXT PRIMARY KEY, v TEXT)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) db.execSQL("CREATE TABLE IF NOT EXISTS settings(k TEXT PRIMARY KEY, v TEXT)")
    }

    // ---------- helpers ----------
    fun scalar(sql: String, args: Array<String> = emptyArray()): Double =
        readableDatabase.rawQuery(sql, args).use { if (it.moveToFirst() && !it.isNull(0)) it.getDouble(0) else 0.0 }

    fun setting(k: String, def: String = ""): String =
        readableDatabase.rawQuery("SELECT v FROM settings WHERE k=?", arrayOf(k))
            .use { if (it.moveToFirst() && !it.isNull(0)) it.getString(0) else def }

    fun putSetting(k: String, v: String) {
        writableDatabase.execSQL("INSERT OR REPLACE INTO settings(k,v) VALUES(?,?)", arrayOf<Any>(k, v))
    }

    // ---------- products ----------
    fun products(q: String = "", limit: Int = 1000): List<Product> {
        val args = mutableListOf<String>()
        var where = ""
        if (q.isNotBlank()) {
            where = " WHERE (p.name LIKE ? OR p.sku LIKE ? OR p.category LIKE ?)"
            val l = "%" + q.trim() + "%"
            args.add(l); args.add(l); args.add(l)
        }
        val out = mutableListOf<Product>()
        readableDatabase.rawQuery("$PRODUCT_SELECT$where ORDER BY p.name LIMIT $limit", args.toTypedArray())
            .use { c -> while (c.moveToNext()) out.add(c.toProduct()) }
        return out
    }

    fun product(sku: String): Product? =
        readableDatabase.rawQuery("$PRODUCT_SELECT WHERE LOWER(p.sku)=LOWER(?)", arrayOf(sku.trim()))
            .use { if (it.moveToFirst()) it.toProduct() else null }

    fun saveProduct(p: Product, isNew: Boolean) {
        require(p.sku.isNotBlank() && p.name.isNotBlank()) { "SKU and name are required" }
        require(p.cost >= 0 && p.price >= 0 && p.opening >= 0 && p.reorder >= 0) { "Numbers cannot be negative" }
        val v = ContentValues().apply {
            put("sku", p.sku); put("category", p.category); put("name", p.name)
            put("opening", p.opening); put("cost", p.cost); put("price", p.price); put("reorder", p.reorder)
        }
        if (isNew) {
            require(product(p.sku) == null) { "SKU already exists: ${p.sku}" }
            writableDatabase.insertOrThrow("products", null, v)
        } else {
            v.remove("sku")
            writableDatabase.update("products", v, "sku=?", arrayOf(p.sku))
        }
    }

    fun deleteProduct(sku: String) {
        val used = scalar(
            "SELECT (SELECT COUNT(*) FROM purchases WHERE sku=?) + (SELECT COUNT(*) FROM sale_items WHERE sku=?)",
            arrayOf(sku, sku)
        )
        require(used == 0.0) { "This product has sales/purchase history and cannot be deleted" }
        writableDatabase.delete("products", "sku=?", arrayOf(sku))
    }

    /** Returns (added, updated). Columns: sku,category,name,opening,cost,price,reorder */
    fun importCsv(text: String): Pair<Int, Int> {
        var added = 0
        var updated = 0
        val db = writableDatabase
        db.beginTransaction()
        try {
            val lines = text.replace("\uFEFF", "").lines()
            for (line in lines) {
                if (line.isBlank()) continue
                val c = parseCsvLine(line)
                if (c.size < 3 || c[0].equals("sku", ignoreCase = true)) continue
                val sku = c[0]
                val existing = product(sku)
                val p = Product(
                    sku, c.getOrElse(1) { "" }, c[2],
                    c.getOrElse(3) { "0" }.d(), c.getOrElse(4) { "0" }.d(),
                    c.getOrElse(5) { "0" }.d(), c.getOrElse(6) { "0" }.d(), 0.0
                )
                if (existing == null) {
                    saveProduct(p, true); added++
                } else {
                    saveProduct(p.copy(sku = existing.sku, opening = existing.opening), false); updated++
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return Pair(added, updated)
    }

    // ---------- sales ----------
    fun addSale(customer: String, payment: String, discount: Double, received: Double, lines: List<CartLine>): Long {
        val clean = lines.filter { it.qty > 0 }
        require(clean.isNotEmpty()) { "Cart is empty" }
        require(discount >= 0 && received >= 0) { "Invalid amount" }
        val db = writableDatabase
        db.beginTransaction()
        try {
            val need = clean.groupBy { it.sku }.mapValues { e -> e.value.sumOf { it.qty } }
            val fresh = HashMap<String, Product>()
            for ((sku, q) in need) {
                val p = product(sku) ?: error("Product not found: $sku")
                require(q <= p.stock + 1e-9) { "Not enough stock: ${p.name} (available ${num(p.stock)})" }
                fresh[sku] = p
            }
            val subtotal = clean.sumOf { it.qty * it.price }
            require(discount <= subtotal + 1e-9) { "Discount is more than the bill" }
            val total = subtotal - discount
            val cogs = clean.sumOf { it.qty * (fresh[it.sku]?.cost ?: it.cost) }
            val counter = setting("inv_counter", "0").toLongOrNull() ?: 0L
            val next = counter + 1
            putSetting("inv_counter", next.toString())
            val invoice = "INV-" + String.format(Locale.US, "%05d", next)
            val v = ContentValues().apply {
                put("date", today()); put("invoice", invoice); put("customer", customer); put("payment", payment)
                put("subtotal", subtotal); put("discount", discount); put("received", received)
                put("total", total); put("cogs", cogs); put("profit", total - cogs)
            }
            val id = db.insertOrThrow("sales", null, v)
            for (l in clean) {
                val cost = fresh[l.sku]?.cost ?: l.cost
                val iv = ContentValues().apply {
                    put("sale_id", id); put("sku", l.sku); put("name", l.name); put("qty", l.qty)
                    put("unit_price", l.price); put("unit_cost", cost); put("line_total", l.qty * l.price)
                }
                db.insertOrThrow("sale_items", null, iv)
            }
            db.setTransactionSuccessful()
            return id
        } finally {
            db.endTransaction()
        }
    }

    fun sale(id: Long): SaleRec? {
        val items = mutableListOf<SaleItem>()
        readableDatabase.rawQuery(
            "SELECT sku,name,qty,unit_price,unit_cost,line_total FROM sale_items WHERE sale_id=? ORDER BY id",
            arrayOf(id.toString())
        ).use { c ->
            while (c.moveToNext()) items.add(SaleItem(c.str(0), c.str(1), c.getDouble(2), c.getDouble(3), c.getDouble(4), c.getDouble(5)))
        }
        return readableDatabase.rawQuery("SELECT $SALE_COLS FROM sales WHERE id=?", arrayOf(id.toString()))
            .use { if (it.moveToFirst()) it.toSale(items) else null }
    }

    fun sales(datePrefix: String = "", dueOnly: Boolean = false, limit: Int = 200): List<SaleRec> {
        val args = mutableListOf<String>()
        val conds = mutableListOf<String>()
        if (datePrefix.isNotBlank()) {
            conds.add("date LIKE ?"); args.add(datePrefix.trim() + "%")
        }
        if (dueOnly) conds.add("total > received")
        val where = if (conds.isEmpty()) "" else " WHERE " + conds.joinToString(" AND ")
        val out = mutableListOf<SaleRec>()
        readableDatabase.rawQuery("SELECT $SALE_COLS FROM sales$where ORDER BY id DESC LIMIT $limit", args.toTypedArray())
            .use { c -> while (c.moveToNext()) out.add(c.toSale()) }
        return out
    }

    fun receiveDue(saleId: Long, amount: Double) {
        val s = sale(saleId) ?: error("Sale not found")
        require(amount > 0 && amount <= s.due + 1e-9) { "Amount must be between 0 and ${plain(s.due)}" }
        writableDatabase.execSQL("UPDATE sales SET received = received + ? WHERE id=?", arrayOf<Any>(amount, saleId))
    }

    /** Deleting a sale automatically returns the items to stock (stock is calculated). */
    fun deleteSale(id: Long) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("sale_items", "sale_id=?", arrayOf(id.toString()))
            db.delete("sales", "id=?", arrayOf(id.toString()))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    // ---------- purchases ----------
    fun addPurchase(date: String, invoice: String, sku: String, qty: Double, cost: Double,
                    supplier: String, status: String, updateCost: Boolean) {
        require(qty > 0 && cost >= 0) { "Enter a valid quantity and cost" }
        require(Regex("\\d{4}-\\d{2}-\\d{2}").matches(date)) { "Date must be YYYY-MM-DD" }
        require(product(sku) != null) { "Product not found" }
        val v = ContentValues().apply {
            put("date", date); put("invoice", invoice); put("sku", sku); put("qty", qty)
            put("unit_cost", cost); put("supplier", supplier); put("payment_status", status)
        }
        writableDatabase.insertOrThrow("purchases", null, v)
        if (updateCost) writableDatabase.execSQL("UPDATE products SET cost=? WHERE sku=?", arrayOf<Any>(cost, sku))
    }

    fun purchases(limit: Int = 100): List<PurchaseRec> {
        val out = mutableListOf<PurchaseRec>()
        readableDatabase.rawQuery(
            "SELECT u.id,u.date,u.invoice,u.sku,COALESCE(p.name,u.sku),u.qty,u.unit_cost,u.supplier,u.payment_status " +
                    "FROM purchases u LEFT JOIN products p ON p.sku=u.sku ORDER BY u.id DESC LIMIT $limit", null
        ).use { c ->
            while (c.moveToNext()) out.add(PurchaseRec(c.getLong(0), c.str(1), c.str(2), c.str(3), c.str(4), c.getDouble(5), c.getDouble(6), c.str(7), c.str(8)))
        }
        return out
    }

    fun markPurchasePaid(id: Long) {
        writableDatabase.execSQL("UPDATE purchases SET payment_status='Paid' WHERE id=?", arrayOf<Any>(id))
    }

    fun deletePurchase(id: Long) {
        writableDatabase.delete("purchases", "id=?", arrayOf(id.toString()))
    }

    // ---------- expenses ----------
    fun addExpense(date: String, cat: String, desc: String, amount: Double, paidBy: String, notes: String) {
        require(amount > 0) { "Enter a valid amount" }
        require(Regex("\\d{4}-\\d{2}-\\d{2}").matches(date)) { "Date must be YYYY-MM-DD" }
        val v = ContentValues().apply {
            put("date", date); put("category", cat); put("description", desc)
            put("amount", amount); put("paid_by", paidBy); put("notes", notes)
        }
        writableDatabase.insertOrThrow("expenses", null, v)
    }

    fun expenses(limit: Int = 100): List<ExpenseRec> {
        val out = mutableListOf<ExpenseRec>()
        readableDatabase.rawQuery("SELECT id,date,category,description,amount,paid_by,notes FROM expenses ORDER BY id DESC LIMIT $limit", null)
            .use { c ->
                while (c.moveToNext()) out.add(ExpenseRec(c.getLong(0), c.str(1), c.str(2), c.str(3), c.getDouble(4), c.str(5), c.str(6)))
            }
        return out
    }

    fun deleteExpense(id: Long) {
        writableDatabase.delete("expenses", "id=?", arrayOf(id.toString()))
    }

    // ---------- reports ----------
    /** prefix: "2026-12" for a month or "2026-12-08" for a day */
    fun stats(prefix: String): Stats {
        val a = arrayOf("$prefix%")
        return Stats(
            sales = scalar("SELECT SUM(total) FROM sales WHERE date LIKE ?", a),
            purchases = scalar("SELECT SUM(qty*unit_cost) FROM purchases WHERE date LIKE ?", a),
            cogs = scalar("SELECT SUM(cogs) FROM sales WHERE date LIKE ?", a),
            gross = scalar("SELECT SUM(profit) FROM sales WHERE date LIKE ?", a),
            expenses = scalar("SELECT SUM(amount) FROM expenses WHERE date LIKE ?", a),
            bills = scalar("SELECT COUNT(*) FROM sales WHERE date LIKE ?", a).toInt(),
            cashIn = scalar("SELECT SUM(MIN(received,total)) FROM sales WHERE date LIKE ?", a),
            purchasesPaid = scalar("SELECT SUM(qty*unit_cost) FROM purchases WHERE date LIKE ? AND payment_status<>'Due'", a)
        )
    }

    fun topItems(prefix: String): List<Triple<String, Double, Double>> {
        val out = mutableListOf<Triple<String, Double, Double>>()
        readableDatabase.rawQuery(
            "SELECT si.name,SUM(si.qty),SUM(si.line_total) FROM sale_items si JOIN sales s ON s.id=si.sale_id " +
                    "WHERE s.date LIKE ? GROUP BY si.sku ORDER BY SUM(si.line_total) DESC LIMIT 10", arrayOf("$prefix%")
        ).use { c -> while (c.moveToNext()) out.add(Triple(c.str(0), c.getDouble(1), c.getDouble(2))) }
        return out
    }

    fun totalDue(): Double = scalar("SELECT SUM(total-received) FROM sales WHERE total>received")
    fun totalPayable(): Double = scalar("SELECT SUM(qty*unit_cost) FROM purchases WHERE payment_status='Due'")
    fun stockValue(): Double = products(limit = 100000).sumOf { it.stock * it.cost }

    // ---------- CSV export ----------
    fun csvSales(): String {
        val sb = StringBuilder("date,invoice,customer,payment,sku,product,qty,unit_price,unit_cost,line_total,bill_discount,bill_total,received\n")
        readableDatabase.rawQuery(
            "SELECT s.date,s.invoice,s.customer,s.payment,i.sku,i.name,i.qty,i.unit_price,i.unit_cost,i.line_total,s.discount,s.total,s.received " +
                    "FROM sales s JOIN sale_items i ON i.sale_id=s.id ORDER BY s.id,i.id", null
        ).use { c ->
            while (c.moveToNext()) {
                val row = (0 until c.columnCount).map { csvCell(c.str(it)) }
                sb.append(row.joinToString(",")).append('\n')
            }
        }
        return sb.toString()
    }

    fun csvStock(): String {
        val sb = StringBuilder("sku,category,name,opening,unit_cost,price,reorder,current_stock,stock_value\n")
        for (p in products(limit = 100000)) {
            sb.append(listOf(p.sku, p.category, p.name, num(p.opening), plain(p.cost), plain(p.price), num(p.reorder), num(p.stock), plain(p.stock * p.cost))
                .joinToString(",") { csvCell(it) }).append('\n')
        }
        return sb.toString()
    }

    // ---------- backup / restore ----------
    private val tables = listOf("products", "purchases", "sales", "sale_items", "expenses", "settings")

    fun backupJson(): String {
        val root = JSONObject().put("format", "zara-pos-backup-v2")
        for (t in tables) {
            val arr = JSONArray()
            readableDatabase.rawQuery("SELECT * FROM $t", null).use { c ->
                while (c.moveToNext()) {
                    val o = JSONObject()
                    for (i in 0 until c.columnCount) {
                        val n = c.getColumnName(i)
                        when (c.getType(i)) {
                            Cursor.FIELD_TYPE_NULL -> o.put(n, JSONObject.NULL)
                            Cursor.FIELD_TYPE_INTEGER -> o.put(n, c.getLong(i))
                            Cursor.FIELD_TYPE_FLOAT -> o.put(n, c.getDouble(i))
                            else -> o.put(n, c.getString(i))
                        }
                    }
                    arr.put(o)
                }
            }
            root.put(t, arr)
        }
        return root.toString(2)
    }

    fun restoreJson(raw: String) {
        val root = JSONObject(raw)
        val fmt = root.optString("format")
        require(fmt == "zara-pos-backup-v1" || fmt == "zara-pos-backup-v2") { "Invalid backup file" }
        val db = writableDatabase
        db.beginTransaction()
        try {
            for (t in listOf("sale_items", "sales", "purchases", "expenses", "products")) db.delete(t, null, null)
            if (root.has("settings")) db.delete("settings", null, null)
            for (t in tables) {
                val a = root.optJSONArray(t) ?: continue
                for (i in 0 until a.length()) {
                    val o = a.getJSONObject(i)
                    val v = ContentValues()
                    val keys = o.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        val x = o.get(k)
                        when {
                            x === JSONObject.NULL -> v.putNull(k)
                            x is Int -> v.put(k, x)
                            x is Long -> v.put(k, x)
                            x is Double -> v.put(k, x)
                            else -> v.put(k, x.toString())
                        }
                    }
                    db.insertOrThrow(t, null, v)
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }
}
