package com.medicalshop.pos

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.Context
import java.io.ByteArrayOutputStream
import java.util.UUID

object ReceiptFmt {
    fun build(db: PosDb, s: SaleRec): String {
        val w = if (db.setting("paper", "58") == "80") 48 else 32
        val sb = StringBuilder()
        fun center(t: String) {
            val x = t.take(w)
            sb.append(" ".repeat((w - x.length) / 2)).append(x).append('\n')
        }
        fun lr(l: String, r: String) {
            val space = w - l.length - r.length
            if (space >= 1) {
                sb.append(l).append(" ".repeat(space)).append(r)
            } else {
                sb.append(l.take(maxOf(0, w - r.length - 1))).append(' ').append(r)
            }
            sb.append('\n')
        }
        fun line() {
            sb.append("-".repeat(w)).append('\n')
        }

        center(db.setting("shop_name", "ZARA SURGICAL STORE"))
        val addr = db.setting("shop_address")
        if (addr.isNotBlank()) center(addr)
        val phone = db.setting("shop_phone")
        if (phone.isNotBlank()) center("Phone: $phone")
        line()
        lr("Invoice: ${s.invoice}", s.date)
        sb.append("Customer: ${s.customer}\n")
        sb.append("Payment: ${s.payment}\n")
        line()
        for (item in s.items) {
            sb.append(item.name.take(w)).append('\n')
            lr("  ${num(item.qty)} x ${plain(item.price)}", plain(item.lineTotal))
        }
        line()
        lr("Subtotal", plain(s.subtotal))
        if (s.discount > 0) lr("Discount", "-" + plain(s.discount))
        lr("TOTAL (Tk)", plain(s.total))
        lr("Received", plain(s.received))
        if (s.received >= s.total) {
            lr("Change", plain(s.received - s.total))
        } else {
            lr("DUE", plain(s.total - s.received))
        }
        line()
        val foot = db.setting("shop_footer", "Thank you for shopping with us!")
        if (foot.isNotBlank()) center(foot)
        return sb.toString()
    }
}

object EscPos {
    private val SPP: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

    /** Thermal printers do not support Bengali glyphs; unsupported characters print as '?'. */
    fun bytes(text: String): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(0x1B, 0x40))
        out.write(text.toByteArray(Charsets.US_ASCII))
        out.write(byteArrayOf(0x0A, 0x0A, 0x0A, 0x0A))
        out.write(byteArrayOf(0x1D, 0x56, 0x42, 0x00))
        return out.toByteArray()
    }

    @SuppressLint("MissingPermission")
    fun send(ctx: Context, address: String, data: ByteArray) {
        val mgr = ctx.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
        val adapter = mgr.adapter ?: error("Bluetooth is not available")
        require(adapter.isEnabled) { "Turn on Bluetooth" }
        val dev = adapter.getRemoteDevice(address)
        val sock = dev.createRfcommSocketToServiceRecord(SPP)
        try {
            adapter.cancelDiscovery()
            sock.connect()
            sock.outputStream.write(data)
            sock.outputStream.flush()
            Thread.sleep(700)
        } finally {
            try {
                sock.close()
            } catch (e: Exception) {
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun bonded(ctx: Context): List<Pair<String, String>> {
        return try {
            val mgr = ctx.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
            val set = mgr.adapter?.bondedDevices ?: emptySet()
            set.map { Pair(it.name ?: "Unknown", it.address) }
        } catch (e: SecurityException) {
            emptyList()
        }
    }
}
