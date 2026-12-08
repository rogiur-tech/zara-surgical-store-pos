package com.medicalshop.pos

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

// ---------------------------------------------------------------- Products

@Composable
fun ProductsScreen(db: PosDb) {
    val ctx = LocalContext.current
    var q by remember { mutableStateOf("") }
    var edit by remember { mutableStateOf<Product?>(null) }
    var adding by remember { mutableStateOf(false) }
    val list = remember(q, App.rev) { db.products(q, 1000) }

    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            try {
                val raw = ctx.contentResolver.openInputStream(uri)!!.bufferedReader().use { it.readText() }
                val r = db.importCsv(raw)
                App.bump()
                App.toast(t("Imported", "ইমপোর্ট হয়েছে") + ": +${r.first} / ~${r.second}")
            } catch (e: Exception) {
                App.toast(e.message ?: "Import failed")
            }
        }
    }

    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { adding = true }, modifier = Modifier.weight(1f)) { Text(t("+ Add Product", "+ নতুন পণ্য")) }
                    OutlinedButton(onClick = { importer.launch(arrayOf("text/*", "text/csv", "application/csv", "*/*")) },
                        modifier = Modifier.weight(1f)) { Text(t("Import CSV", "CSV ইমপোর্ট")) }
                }
                Field(t("Search name / SKU / category", "নাম / SKU / ক্যাটাগরি খুঁজুন"), q) { q = it }
                Text("${list.size} ${t("products", "টি পণ্য")}  •  CSV: sku,category,name,opening,cost,price,reorder",
                    style = MaterialTheme.typography.bodySmall)
            }
        }
        items(list, key = { it.sku }) { p ->
            ElevatedCard(Modifier.fillMaxWidth().clickable { edit = p }) {
                Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(p.name, style = MaterialTheme.typography.titleSmall)
                        Text("${p.sku} • ${p.category}", style = MaterialTheme.typography.bodySmall)
                        Text("${t("Cost", "ক্রয়")} ${money(p.cost)}  •  ${t("Reorder", "রিঅর্ডার")} ${num(p.reorder)}", style = MaterialTheme.typography.bodySmall)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(money(p.price), style = MaterialTheme.typography.titleSmall)
                        Text("${t("Stock", "স্টক")} ${num(p.stock)}",
                            color = if (p.stock <= p.reorder) MaterialTheme.colorScheme.error else Color.Unspecified)
                    }
                }
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }

    if (adding || edit != null) {
        ProductDialog(db, edit) { adding = false; edit = null }
    }
}

@Composable
fun ProductDialog(db: PosDb, initial: Product?, onDismiss: () -> Unit) {
    var sku by remember { mutableStateOf(initial?.sku ?: "") }
    var cat by remember { mutableStateOf(initial?.category ?: "") }
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var opening by remember { mutableStateOf(initial?.let { num(it.opening) } ?: "0") }
    var cost by remember { mutableStateOf(initial?.let { plain(it.cost) } ?: "") }
    var price by remember { mutableStateOf(initial?.let { plain(it.price) } ?: "") }
    var reorder by remember { mutableStateOf(initial?.let { num(it.reorder) } ?: "5") }
    var confirmDelete by remember { mutableStateOf(false) }
    val isNew = initial == null

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isNew) t("Add Product", "নতুন পণ্য") else t("Edit Product", "পণ্য সম্পাদনা")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (isNew) Field("SKU / Barcode", sku) { sku = it } else Text("SKU: $sku", style = MaterialTheme.typography.titleSmall)
                Field(t("Category", "ক্যাটাগরি"), cat) { cat = it }
                Field(t("Product name", "পণ্যের নাম"), name) { name = it }
                Field(t("Opening quantity", "প্রারম্ভিক স্টক"), opening, true) { opening = it }
                Field(t("Unit cost (৳)", "ক্রয়মূল্য (৳)"), cost, true) { cost = it }
                Field(t("Selling price (৳)", "বিক্রয়মূল্য (৳)"), price, true) { price = it }
                Field(t("Reorder level", "রিঅর্ডার লেভেল"), reorder, true) { reorder = it }
                if (!isNew) {
                    TextButton(onClick = { confirmDelete = true }) {
                        Text(t("Delete product", "পণ্য মুছুন"), color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                try {
                    db.saveProduct(Product(sku.trim(), cat.trim(), name.trim(), opening.d(), cost.d(), price.d(), reorder.d(), 0.0), isNew)
                    App.bump()
                    App.toast(t("Product saved", "পণ্য সংরক্ষিত"))
                    onDismiss()
                } catch (e: Exception) {
                    App.toast(e.message ?: "Error")
                }
            }) { Text(t("Save", "সংরক্ষণ")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(t("Cancel", "বাতিল")) } }
    )

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(t("Delete this product?", "এই পণ্য মুছবেন?")) },
            text = { Text(name) },
            confirmButton = {
                TextButton(onClick = {
                    try {
                        db.deleteProduct(sku)
                        App.bump()
                        confirmDelete = false
                        onDismiss()
                    } catch (e: Exception) {
                        confirmDelete = false
                        App.toast(e.message ?: "Error")
                    }
                }) { Text(t("Delete", "মুছুন"), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(t("Cancel", "বাতিল")) } }
        )
    }
}

// ---------------------------------------------------------------- Purchases

@Composable
fun PurchaseScreen(db: PosDb) {
    var query by remember { mutableStateOf("") }
    var picked by remember { mutableStateOf<Product?>(null) }
    var date by remember { mutableStateOf(today()) }
    var invoice by remember { mutableStateOf("") }
    var qty by remember { mutableStateOf("") }
    var cost by remember { mutableStateOf("") }
    var supplier by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("Paid") }
    var updateCost by remember { mutableStateOf(true) }
    val results = remember(query, App.rev) { if (query.isBlank() || picked != null) emptyList() else db.products(query, 8) }
    val history = remember(App.rev) { db.purchases(60) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Spacer(Modifier.height(4.dp))
        Heading(t("Stock In / Purchase", "পণ্য ক্রয় (স্টক ইন)"))
        val p = picked
        if (p == null) {
            Field(t("Search product", "পণ্য খুঁজুন"), query) { query = it }
            results.forEach { r ->
                ElevatedCard(Modifier.fillMaxWidth().clickable { picked = r; cost = plain(r.cost); query = "" }) {
                    Text("${r.name} • ${r.sku} • ${t("Stock", "স্টক")} ${num(r.stock)}", Modifier.padding(10.dp))
                }
            }
        } else {
            ElevatedCard(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(p.name, style = MaterialTheme.typography.titleSmall)
                        Text("${p.sku} • ${t("Current stock", "বর্তমান স্টক")} ${num(p.stock)}", style = MaterialTheme.typography.bodySmall)
                    }
                    TextButton(onClick = { picked = null }) { Text(t("Change", "পরিবর্তন")) }
                }
            }
        }
        Field(t("Date (YYYY-MM-DD)", "তারিখ (YYYY-MM-DD)"), date) { date = it }
        Field(t("Supplier invoice no.", "সাপ্লায়ার ইনভয়েস নং"), invoice) { invoice = it }
        Field(t("Quantity", "পরিমাণ"), qty, true) { qty = it }
        Field(t("Unit cost (৳)", "একক ক্রয়মূল্য (৳)"), cost, true) { cost = it }
        Field(t("Supplier", "সাপ্লায়ার"), supplier) { supplier = it }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("Paid", "Due").forEach { s ->
                FilterChip(selected = status == s, onClick = { status = s }, label = { Text(if (s == "Paid") t("Paid", "পরিশোধিত") else t("Due (payable)", "বাকি")) })
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = updateCost, onCheckedChange = { updateCost = it })
            Text(t("Update product unit cost to this cost", "পণ্যের ক্রয়মূল্য এই দামে আপডেট করুন"))
        }
        Button(
            enabled = picked != null,
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                try {
                    db.addPurchase(date.trim(), invoice, picked!!.sku, qty.d(), cost.d(), supplier, status, updateCost)
                    picked = null; qty = ""; cost = ""; invoice = ""
                    App.bump()
                    App.toast(t("Purchase saved", "ক্রয় সংরক্ষিত"))
                } catch (e: Exception) {
                    App.toast(e.message ?: "Error")
                }
            }
        ) { Text(t("Save Purchase", "ক্রয় সংরক্ষণ")) }

        HorizontalDivider()
        Heading(t("Recent purchases", "সাম্প্রতিক ক্রয়"))
        history.forEach { h ->
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(10.dp)) {
                    Text("${h.name} • ${h.sku}", style = MaterialTheme.typography.titleSmall)
                    Text("${h.date} • ${t("Qty", "পরিমাণ")} ${num(h.qty)} × ${plain(h.cost)} = ${money(h.qty * h.cost)}", style = MaterialTheme.typography.bodySmall)
                    Text("${h.supplier} ${if (h.invoice.isNotBlank()) "• #" + h.invoice else ""} • ${h.status}",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (h.status == "Due") MaterialTheme.colorScheme.error else Color.Unspecified)
                    Row {
                        if (h.status == "Due") {
                            TextButton(onClick = { db.markPurchasePaid(h.id); App.bump() }) { Text(t("Mark paid", "পরিশোধ করা হয়েছে")) }
                        }
                        TextButton(onClick = { db.deletePurchase(h.id); App.bump() }) {
                            Text(t("Delete", "মুছুন"), color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}
