package com.medicalshop.pos

import android.content.Context
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

fun writeUri(ctx: Context, uri: Uri, text: String) {
    ctx.contentResolver.openOutputStream(uri)!!.use { it.write(text.toByteArray(Charsets.UTF_8)) }
}

@Composable
fun SubHeader(title: String, onBack: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = onBack) { Text("← " + t("Back", "পেছনে")) }
        Text(title, style = MaterialTheme.typography.titleLarge)
    }
}

@Composable
fun MoreScreen(db: PosDb, onReceipt: (SaleRec) -> Unit) {
    var sub by remember { mutableStateOf("") }
    BackHandler(enabled = sub.isNotEmpty()) { sub = "" }
    val back = { sub = "" }
    when (sub) {
        "exp" -> ExpensesScreen(db, back)
        "hist" -> HistoryScreen(db, back, onReceipt)
        "rep" -> ReportsScreen(db, back)
        "set" -> SettingsScreen(db, back)
        "bak" -> BackupScreen(db, back)
        else -> {
            val items = listOf(
                "exp" to t("Expenses", "খরচ"),
                "hist" to t("Sales history & dues", "বিক্রয় ইতিহাস ও বাকি"),
                "rep" to t("Reports & profit", "রিপোর্ট ও লাভ"),
                "set" to t("Settings (shop, printer)", "সেটিংস (দোকান, প্রিন্টার)"),
                "bak" to t("Backup & restore", "ব্যাকআপ ও রিস্টোর")
            )
            Column(Modifier.fillMaxSize().padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items.forEach { (key, label) ->
                    ElevatedCard(Modifier.fillMaxWidth().clickable { sub = key }) {
                        Text(label, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(18.dp))
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Expenses

@Composable
fun ExpensesScreen(db: PosDb, onBack: () -> Unit) {
    var date by remember { mutableStateOf(today()) }
    var cat by remember { mutableStateOf("Rent") }
    var desc by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    var paid by remember { mutableStateOf("Cash") }
    var notes by remember { mutableStateOf("") }
    val list = remember(App.rev) { db.expenses(80) }
    val cats = listOf("Rent", "Salary", "Electricity", "Transport", "Bank charges", "Expiry/Damage", "Other")

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SubHeader(t("Expenses", "খরচ"), onBack)
        Text(t("Category", "ক্যাটাগরি"))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            cats.forEach { c -> FilterChip(selected = cat == c, onClick = { cat = c }, label = { Text(c) }) }
        }
        Field(t("Date (YYYY-MM-DD)", "তারিখ (YYYY-MM-DD)"), date) { date = it }
        Field(t("Description", "বিবরণ"), desc) { desc = it }
        Field(t("Amount (৳)", "পরিমাণ (৳)"), amount, true) { amount = it }
        Field(t("Paid by", "পরিশোধ মাধ্যম"), paid) { paid = it }
        Field(t("Notes", "নোট"), notes) { notes = it }
        Button(modifier = Modifier.fillMaxWidth(), onClick = {
            try {
                db.addExpense(date.trim(), cat, desc, amount.d(), paid, notes)
                desc = ""; amount = ""; notes = ""
                App.bump()
                App.toast(t("Expense saved", "খরচ সংরক্ষিত"))
            } catch (e: Exception) {
                App.toast(e.message ?: "Error")
            }
        }) { Text(t("Save Expense", "খরচ সংরক্ষণ")) }
        HorizontalDivider()
        list.forEach { e ->
            ElevatedCard(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("${e.category} • ${money(e.amount)}", style = MaterialTheme.typography.titleSmall)
                        Text("${e.date} • ${e.description}", style = MaterialTheme.typography.bodySmall)
                    }
                    TextButton(onClick = { db.deleteExpense(e.id); App.bump() }) { Text("✕", color = MaterialTheme.colorScheme.error) }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

// ---------------------------------------------------------------- Sales history

@Composable
fun HistoryScreen(db: PosDb, onBack: () -> Unit, onReceipt: (SaleRec) -> Unit) {
    var dueOnly by remember { mutableStateOf(false) }
    var prefix by remember { mutableStateOf("") }
    val list = remember(dueOnly, prefix, App.rev) { db.sales(prefix, dueOnly, 150) }
    var collect by remember { mutableStateOf<SaleRec?>(null) }
    var amount by remember { mutableStateOf("") }
    var del by remember { mutableStateOf<SaleRec?>(null) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SubHeader(t("Sales history", "বিক্রয় ইতিহাস"), onBack)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(selected = !dueOnly, onClick = { dueOnly = false }, label = { Text(t("All", "সব")) })
            FilterChip(selected = dueOnly, onClick = { dueOnly = true }, label = { Text(t("Due only", "শুধু বাকি")) })
        }
        Field(t("Date filter (e.g. 2026-12 or 2026-12-08)", "তারিখ ফিল্টার (যেমন 2026-12)"), prefix) { prefix = it }
        list.forEach { s ->
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(10.dp)) {
                    Text("${s.invoice} • ${money(s.total)}", style = MaterialTheme.typography.titleSmall)
                    Text("${s.date} • ${s.customer} • ${s.payment}", style = MaterialTheme.typography.bodySmall)
                    if (s.due > 0) Text("${t("Due", "বাকি")}: ${money(s.due)}", color = MaterialTheme.colorScheme.error)
                    Row {
                        TextButton(onClick = { db.sale(s.id)?.let(onReceipt) }) { Text(t("Receipt", "রিসিপ্ট")) }
                        if (s.due > 0) TextButton(onClick = { collect = s; amount = plain(s.due) }) { Text(t("Receive due", "বাকি আদায়")) }
                        TextButton(onClick = { del = s }) { Text(t("Delete", "মুছুন"), color = MaterialTheme.colorScheme.error) }
                    }
                }
            }
        }
        if (list.isEmpty()) Text(t("No sales found.", "কোনো বিক্রয় পাওয়া যায়নি।"))
        Spacer(Modifier.height(16.dp))
    }

    val c = collect
    if (c != null) {
        AlertDialog(
            onDismissRequest = { collect = null },
            title = { Text("${c.invoice} — ${t("Receive due", "বাকি আদায়")}") },
            text = { Field(t("Amount (৳)", "পরিমাণ (৳)"), amount, true) { amount = it } },
            confirmButton = {
                TextButton(onClick = {
                    try {
                        db.receiveDue(c.id, amount.d())
                        collect = null
                        App.bump()
                        App.toast(t("Payment recorded", "পেমেন্ট সংরক্ষিত"))
                    } catch (e: Exception) {
                        App.toast(e.message ?: "Error")
                    }
                }) { Text(t("Save", "সংরক্ষণ")) }
            },
            dismissButton = { TextButton(onClick = { collect = null }) { Text(t("Cancel", "বাতিল")) } }
        )
    }
    val d = del
    if (d != null) {
        AlertDialog(
            onDismissRequest = { del = null },
            title = { Text(t("Delete this sale?", "এই বিক্রয় মুছবেন?")) },
            text = { Text("${d.invoice} — ${t("Items will return to stock.", "পণ্য স্টকে ফিরে যাবে।")}") },
            confirmButton = {
                TextButton(onClick = {
                    db.deleteSale(d.id); del = null; App.bump()
                }) { Text(t("Delete", "মুছুন"), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { del = null }) { Text(t("Cancel", "বাতিল")) } }
        )
    }
}

// ---------------------------------------------------------------- Reports

@Composable
fun ReportsScreen(db: PosDb, onBack: () -> Unit) {
    val ctx = LocalContext.current
    var month by remember { mutableStateOf(today().take(7)) }
    var kind by remember { mutableStateOf("sales") }
    val st = remember(month, App.rev) { db.stats(month) }
    val top = remember(month, App.rev) { db.topItems(month) }
    val stockValue = remember(App.rev) { db.stockValue() }
    val due = remember(App.rev) { db.totalDue() }
    val payable = remember(App.rev) { db.totalPayable() }
    val target = db.setting("target_sales", "300000").d()
    val fixed = db.setting("fixed_costs", "31500").d()
    val margin = db.setting("target_margin", "20").d() / 100.0

    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) {
            try {
                writeUri(ctx, uri, if (kind == "sales") db.csvSales() else db.csvStock())
                App.toast(t("File saved", "ফাইল সংরক্ষিত"))
            } catch (e: Exception) {
                App.toast(e.message ?: "Error")
            }
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SubHeader(t("Reports", "রিপোর্ট"), onBack)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(onClick = { month = shiftMonth(month, -1) }) { Text("◀") }
            Text(month, style = MaterialTheme.typography.titleLarge)
            OutlinedButton(onClick = { month = shiftMonth(month, 1) }) { Text("▶") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Metric(t("Total sales", "মোট বিক্রয়"), st.sales, Modifier.weight(1f))
            ElevatedCard(Modifier.weight(1f)) {
                Column(Modifier.padding(12.dp)) {
                    Text(t("Bills", "বিল"), style = MaterialTheme.typography.bodySmall)
                    Text(st.bills.toString(), style = MaterialTheme.typography.titleLarge)
                }
            }
        }
        Metric(t("Inventory purchases (cash out for stock)", "পণ্য ক্রয়"), st.purchases)
        Metric(t("Cost of goods sold (COGS)", "বিক্রিত পণ্যের ক্রয়মূল্য (COGS)"), st.cogs)
        Metric(t("Gross profit", "মোট লাভ"), st.gross)
        Metric(t("Operating expenses", "পরিচালন খরচ"), st.expenses)
        Metric(t("Estimated net profit (Gross − Expenses)", "আনুমানিক নিট লাভ (মোট লাভ − খরচ)"), st.net, negativeRed = true)
        Metric(t("Cash movement (received − paid purchases − expenses)", "ক্যাশ মুভমেন্ট (প্রাপ্ত − পরিশোধিত ক্রয় − খরচ)"), st.cash, negativeRed = true)
        val gm = if (st.sales > 0) st.gross / st.sales * 100 else 0.0
        Text("${t("Gross margin", "গ্রস মার্জিন")}: ${plain(gm)}%  (${t("target", "লক্ষ্য")} ${plain(margin * 100)}%)")
        if (target > 0) Text("${t("Sales target achieved", "বিক্রয় লক্ষ্য অর্জন")}: ${plain(st.sales / target * 100)}%  (${money(target)})")
        if (margin > 0) Text("${t("Break-even sales at target margin", "ব্রেক-ইভেন বিক্রয়")}: ${money(fixed / margin)}")
        Text(t("Note: purchases are cash out; only COGS is deducted for profit — they are not subtracted twice.",
            "নোট: ক্রয় হলো ক্যাশ আউট; লাভ হিসাবে শুধু COGS বাদ যায় — দুইবার বাদ দেওয়া হয়নি।"), style = MaterialTheme.typography.bodySmall)
        HorizontalDivider()
        Metric(t("Stock value (at cost)", "স্টকের মূল্য (ক্রয়মূল্যে)"), stockValue)
        Metric(t("Customer dues (receivable)", "কাস্টমারের বাকি"), due)
        Metric(t("Supplier dues (payable)", "সাপ্লায়ারের বাকি"), payable)
        HorizontalDivider()
        Heading(t("Top selling items", "সবচেয়ে বেশি বিক্রিত"))
        if (top.isEmpty()) Text("—")
        top.forEach { Text("• ${it.first} — ${num(it.second)} pcs — ${money(it.third)}") }
        HorizontalDivider()
        Heading(t("Export for accountant / Excel", "হিসাবরক্ষক / Excel এর জন্য এক্সপোর্ট"))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { kind = "sales"; exporter.launch("zara-sales-${today()}.csv") }, modifier = Modifier.weight(1f)) {
                Text(t("Sales CSV", "বিক্রয় CSV"))
            }
            OutlinedButton(onClick = { kind = "stock"; exporter.launch("zara-stock-${today()}.csv") }, modifier = Modifier.weight(1f)) {
                Text(t("Stock CSV", "স্টক CSV"))
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

// ---------------------------------------------------------------- Settings

@Composable
fun SettingsScreen(db: PosDb, onBack: () -> Unit) {
    val ctx = LocalContext.current
    var name by remember { mutableStateOf(db.setting("shop_name", "ZARA SURGICAL STORE")) }
    var address by remember { mutableStateOf(db.setting("shop_address")) }
    var phone by remember { mutableStateOf(db.setting("shop_phone")) }
    var footer by remember { mutableStateOf(db.setting("shop_footer", "Thank you for shopping with us!")) }
    var paper by remember { mutableStateOf(db.setting("paper", "58")) }
    var targetSales by remember { mutableStateOf(db.setting("target_sales", "300000")) }
    var fixed by remember { mutableStateOf(db.setting("fixed_costs", "31500")) }
    var margin by remember { mutableStateOf(db.setting("target_margin", "20")) }
    var printerName by remember { mutableStateOf(db.setting("printer_name")) }
    var showPrinters by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SubHeader(t("Settings", "সেটিংস"), onBack)
        Heading(t("Shop / receipt header", "দোকান / রিসিপ্ট হেডার"))
        Field(t("Shop name", "দোকানের নাম"), name) { name = it }
        Field(t("Address", "ঠিকানা"), address) { address = it }
        Field(t("Phone", "ফোন"), phone) { phone = it }
        Field(t("Receipt footer", "রিসিপ্ট ফুটার"), footer) { footer = it }
        Heading(t("Business targets", "ব্যবসার লক্ষ্য"))
        Field(t("Monthly sales target (৳)", "মাসিক বিক্রয় লক্ষ্য (৳)"), targetSales, true) { targetSales = it }
        Field(t("Monthly fixed costs (৳)", "মাসিক নির্ধারিত খরচ (৳)"), fixed, true) { fixed = it }
        Field(t("Target gross margin (%)", "লক্ষ্য গ্রস মার্জিন (%)"), margin, true) { margin = it }
        Heading(t("Bluetooth printer", "ব্লুটুথ প্রিন্টার"))
        Text(t("Paper width", "কাগজের প্রস্থ"))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(selected = paper == "58", onClick = { paper = "58" }, label = { Text("58 mm") })
            FilterChip(selected = paper == "80", onClick = { paper = "80" }, label = { Text("80 mm") })
        }
        Text("${t("Selected printer", "নির্বাচিত প্রিন্টার")}: ${if (printerName.isBlank()) "—" else printerName}")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { showPrinters = true }, modifier = Modifier.weight(1f)) { Text(t("Choose printer", "প্রিন্টার বাছুন")) }
            OutlinedButton(onClick = {
                db.putSetting("paper", paper)
                printText(ctx, db, "ZARA POS\nTEST PRINT\n" + "-".repeat(if (paper == "80") 48 else 32) + "\nOK\n")
            }, modifier = Modifier.weight(1f)) { Text(t("Test print", "টেস্ট প্রিন্ট")) }
        }
        Text(t("First pair the printer in the phone's Bluetooth settings. Receipts print in English/numbers (thermal printers cannot print Bengali letters).",
            "আগে ফোনের Bluetooth সেটিংসে প্রিন্টার পেয়ার করুন। রিসিপ্ট ইংরেজি/সংখ্যায় প্রিন্ট হবে (থার্মাল প্রিন্টারে বাংলা অক্ষর ছাপে না)।"),
            style = MaterialTheme.typography.bodySmall)
        Button(modifier = Modifier.fillMaxWidth(), onClick = {
            db.putSetting("shop_name", name.trim()); db.putSetting("shop_address", address.trim())
            db.putSetting("shop_phone", phone.trim()); db.putSetting("shop_footer", footer.trim())
            db.putSetting("paper", paper); db.putSetting("target_sales", targetSales)
            db.putSetting("fixed_costs", fixed); db.putSetting("target_margin", margin)
            App.bump()
            App.toast(t("Settings saved", "সেটিংস সংরক্ষিত"))
        }) { Text(t("Save Settings", "সেটিংস সংরক্ষণ")) }
        Spacer(Modifier.height(16.dp))
    }

    if (showPrinters) {
        val devices = remember { EscPos.bonded(ctx) }
        AlertDialog(
            onDismissRequest = { showPrinters = false },
            title = { Text(t("Paired Bluetooth devices", "পেয়ার করা ব্লুটুথ ডিভাইস")) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (devices.isEmpty()) {
                        Text(t("No paired devices found. Pair your printer in phone Bluetooth settings and allow the Bluetooth permission.",
                            "কোনো পেয়ার করা ডিভাইস নেই। ফোনের Bluetooth সেটিংসে প্রিন্টার পেয়ার করুন এবং পারমিশন দিন।"))
                    }
                    devices.forEach { (n, a) ->
                        TextButton(onClick = {
                            db.putSetting("printer_addr", a); db.putSetting("printer_name", n)
                            printerName = n; showPrinters = false
                        }) { Text("$n  ($a)") }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showPrinters = false }) { Text(t("Close", "বন্ধ")) } }
        )
    }
}

// ---------------------------------------------------------------- Backup

@Composable
fun BackupScreen(db: PosDb, onBack: () -> Unit) {
    val ctx = LocalContext.current
    var pending by remember { mutableStateOf<String?>(null) }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            try {
                writeUri(ctx, uri, db.backupJson())
                App.toast(t("Backup saved", "ব্যাকআপ সংরক্ষিত"))
            } catch (e: Exception) {
                App.toast(e.message ?: "Error")
            }
        }
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            try {
                pending = ctx.contentResolver.openInputStream(uri)!!.bufferedReader().use { it.readText() }
            } catch (e: Exception) {
                App.toast(e.message ?: "Error")
            }
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SubHeader(t("Backup & restore", "ব্যাকআপ ও রিস্টোর"), onBack)
        Text(t("All data is stored only on this phone. Export a backup every day and keep a copy in Google Drive / WhatsApp / a PC. Restoring replaces all current data.",
            "সব ডেটা শুধু এই ফোনে থাকে। প্রতিদিন ব্যাকআপ নিন এবং Google Drive / WhatsApp / পিসিতে কপি রাখুন। রিস্টোর করলে বর্তমান সব ডেটা প্রতিস্থাপিত হবে।"))
        Button(modifier = Modifier.fillMaxWidth(), onClick = { export.launch("zara-pos-backup-${today()}.json") }) {
            Text(t("Export Backup", "ব্যাকআপ এক্সপোর্ট"))
        }
        OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = { importer.launch(arrayOf("application/json", "text/*", "*/*")) }) {
            Text(t("Restore Backup", "ব্যাকআপ রিস্টোর"))
        }
    }
    val p = pending
    if (p != null) {
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text(t("Replace all data?", "সব ডেটা প্রতিস্থাপন করবেন?")) },
            text = { Text(t("Current products, sales, purchases and expenses will be replaced by the backup file.", "বর্তমান পণ্য, বিক্রয়, ক্রয় ও খরচ ব্যাকআপ ফাইল দিয়ে প্রতিস্থাপিত হবে।")) },
            confirmButton = {
                TextButton(onClick = {
                    try {
                        db.restoreJson(p)
                        App.bump()
                        App.toast(t("Restore complete", "রিস্টোর সম্পন্ন"))
                    } catch (e: Exception) {
                        App.toast(e.message ?: "Restore failed")
                    }
                    pending = null
                }) { Text(t("Restore", "রিস্টোর"), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { pending = null }) { Text(t("Cancel", "বাতিল")) } }
        )
    }
}
