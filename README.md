# Zara Surgical Store POS — Android (offline)

Full offline POS for a surgical / medical shop, built from your Excel workbook logic
(Products, Purchases, Sales, Expenses, Dashboard, POS Entry, Receipt) and your MVP source.

## Features
- Multi-item cart POS, search or scan (USB/Bluetooth barcode scanners that act as a keyboard work in the search box)
- Payment: Cash / bKash / Nagad / Card / Due, discount, received, change, customer due + "Receive due"
- Receipt: on-screen, Share (WhatsApp etc.), Bluetooth 58mm/80mm ESC/POS thermal print
- Products: add / edit / delete, CSV import (see products-template.csv), low-stock alerts
- Purchases (stock in): supplier, invoice, paid/due, updates unit cost, mark supplier bill paid
- Expenses, sales history (view receipt, delete sale = stock returns)
- Reports: monthly sales, purchases, COGS, gross profit, expenses, net profit, cash movement,
  margin, target, break-even, stock value, customer dues, supplier dues, top items
- CSV export (sales, stock) for Excel / accountant
- JSON backup & restore, Bengali / English toggle
- Stock is always calculated: opening + purchases − sold (same as the workbook)

## Build the APK without installing Android Studio (GitHub)
1. Create a free GitHub account → New repository (private is fine).
2. Upload ALL files of this folder (including the hidden `.github` folder) to the repository.
3. Open the **Actions** tab → "Build APK" → **Run workflow**.
4. After ~5–8 minutes open the finished run → **Artifacts → Zara-Surgical-POS-APK** → download the zip → extract `app-debug.apk`.
5. Copy to the phone, allow "Install unknown apps", install.

## Or build with Android Studio
Open this folder in Android Studio (Ladybug or newer, JDK 17) → Build > Build APK(s).

## First-time setup in the app
1. More → Settings: shop name, address, phone, paper width, printer (pair the printer in phone Bluetooth first).
2. Products: add items or import CSV. Opening quantity = stock you have today.
3. Sell. Back up every day: More → Backup & restore.

## Notes
- Thermal printers cannot print Bengali letters; receipts print in English/numbers.
- Data lives only on the phone. Keep backups.
- Not yet included: camera barcode scanning, multiple users/login, batch & expiry dates, GST/VAT.
