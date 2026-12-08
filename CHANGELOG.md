# Changelog

## [1.0.0] - 2026-12-08

Rilis produksi pertama **GukGukCraft-CustomFishing** (author: `Ardgin`).

### Identitas & Kompatibilitas
- Nama plugin resmi: **`GukGukCraft-CustomFishing`** (`GukGukCraft-CustomFishing-1.0.0.jar`).
- Command (`/fish`, `/ggfish`), permission (`ggfish.*`), PlaceholderAPI (`%ggfish_*%`), namespace ItemsAdder (`ggfish:*`), PDC keys (`ggfish:*`), dan tabel MySQL (`gf_*`) dipertahankan tetap agar 100% kompatibel tanpa migrasi.
- Target server: **Purpur / Paper `1.21.3 – 1.21.11+`** (Java 21+, MySQL 8.x HikariCP).

### Konten Produksi
- **Tackle:** 10 Rods, 7 Reels, 8 Lines, 6 Standard Hooks, 7 Predator Lures, 10 Baits.
- **Spesies & Zona:** 48 spesies ikan lintas 5 zona (`home_island`, `deepwood`, `coastal_bay`, `mirefen`, `deep_sea`) + 3 spesies event (*Megalodon*, dll.) + 4 pelabuhan (`P1`, `P2`, `P5`, `P8`).
- **Progresi:** 12 Zone Missions, 8 Badges, Bestiary & Global Records, Leaderboard, Daily Harbour Demand.
- **Resource Pack (ItemsAdder):** 126 item siap pakai termasuk 10 model rod normal/cast & model 3D Megalodon.

### Minigame, Cross-Platform, & UI
- Kalibrasi minigame taktis: Peak-Only Line Snap (`>= 96%`), Anti-Shift-Spam Line Jerk dengan hukum kuadratik `DRAG III`, serta dukungan `BOSSBAR_ONLY` dan Zero-Jitter Fixed-Width HUD.
- Deteksi otomatis **Bedrock Edition** via Floodgate/Geyser (kontrol tap `LEFT_CLICK` + HUD Clean Unicode).
- Kunci dismount di atas `Boat`, `ChestBoat`, `BambooRaft`, & `Nautilus` selama duel dan *Hook-Set*.
- In-place GUI refresh (tanpa kedip/reset kursor) di seluruh 12 GUI pemain & NPC.

### Integrasi Ekosistem & Anti-Eksploitasi
- **AuraSkills 2.x (Soft-Depend Modular):** Sinkronisasi Fishing XP (`xp-multiplier: 0.35`), Luck synergy terbatas (`max +8.0`), dan pause ActionBar otomatis selama duel.
- **Slimefun4 & Multi-Plugin Hardening:**
  - Base material 47 item ikan & 48 fallback dialihkan ke `NAUTILUS_SHELL` (kebal Cooler, Food Composter, Electric Furnace, ExoticGarden, resep kertas, & Villager Fisherman).
  - 31 event guard di `SoulboundGuardListener` (blokir Dispenser/Dropper multiblock, GUI holder Slimefun, Campfire, Hopper pickup, Crafter 1.21+, ArmorStand, ItemMerge, proteksi Trophy Plaque, serta `onDeath` priority `LOWEST` untuk Grave/DeathChest).
  - Deduplikasi otomatis `EQUIPPED_ROD`, validasi kepemilikan saat cast, serta auto-restore ikan ke `gf_fish_net` jika pemain terputus di tengah transaksi withdraw/trophy/API.
- **Anti-Macro & Database Concurrency:** Deteksi reaksi wall-clock ms, `LineTangledGui` 21-slot anti-packet-click, `ConcurrentHashMap` + `AtomicLong` versioning di `PlayerProfile`, serta atomic `catch_id` locking.
