# GukGukCraft-CustomFishing (`v1.0.0`)

Plugin custom fishing taktis & realistis untuk **GukGukCraft Frontier Map** — mendukung **Java Edition & Bedrock Edition** (Geyser/Floodgate), **Purpur/Paper `1.21.3 – 1.21.11+`**, **MySQL 8.x (HikariCP)**, **ItemsAdder 4.x**, **Vault**, **PlaceholderAPI**, **WorldGuard**, dan **AuraSkills 2.x**.

---

## Fitur Utama

- **Tactical Rig System (Fishing Planet Inspired):**
  - 10 Rods, 7 Reels, 8 Lines (Spool 100m), 6 Standard Hooks, 7 Predator Lures, 10 Baits, 4 Preset Rig Slots.
  - Rod & Reel permanen + soulbound di `Rod Locker` dengan mekanik durability, repair, & sell-back dinamis.
  - Evaluasi keseimbangan Rig (`Balanced` / `Mismatched` / `Risky`) dan `DepthSelector` (Surface / Mid / Bottom).
- **Minigame Duel Realistis & Cross-Platform:**
  - **Java:** Hold/Release `Shift` (`PlayerInputEvent`) + tombol `[F]` untuk mengganti `DRAG I–III` + Anti-Shift-Spam Line Jerk.
  - **Bedrock (Geyser/Floodgate):** Otomatis berpindah ke kontrol tap `LEFT_CLICK` & HUD Clean Unicode bebas glitch.
  - **Aquatic Mount Lock:** Mengunci dismount saat duel di atas `Boat`, `ChestBoat`, `BambooRaft`, dan `Nautilus` (`1.21.11+`).
  - **Zero-Jitter HUD:** ActionBar + BossBar (mendukung mode `BOSSBAR_ONLY` untuk kompatibilitas maksimal).
- **48 Spesies Ikan & 5 Zona Frontier:**
  - 5 Zona (`home_island`, `deepwood`, `coastal_bay`, `mirefen`, `deep_sea`) + 4 Weight Tiers realistis (`YOUNG`, `COMMON`, `TROPHY`, `UNIQUE`).
  - 126 aset resource pack **ItemsAdder** (10 model rod normal/cast, 46 ikon ikan 2D, model 3D Megalodon, & custom UI).
- **Penyimpanan & Ekonomi Pelabuhan:**
  - **Virtual Fish Net** + **Physical Fish Mode** (overflow ke inventory, non-stackable UUID, bisa disimpan di Chest/Trade/AH).
  - **Hold Fish (Virtual Flex Mode)** dengan proteksi soulbound total.
  - **3 NPC Pelabuhan (`P1, P2, P5, P8`):** Tackle & Repair Shop, Fish Merchant (Daily Harbour Demand +15% & kuota harian reset 00:00 WIB), serta Trophy/Taxidermy Trade.
- **Forecast, World Events, Progression, & Anti-Macro:**
  - `ServerFishingClock` internal persisten di MySQL (kebal Night Skip & `/time set`).
  - Rare Hunt Event (*Megalodon Hunt* dengan Vortex `ItemDisplay` spiral khusus permukaan air) & Seasonal Events + Discord Webhook.
  - Bestiary, Global Records, 12 Zone Missions, 8 Badges, Leaderboard, dan Anti-Macro (`LineTangledGui`).
- **Ekosistem & Anti-Eksploitasi:**
  - 31 event guard di `SoulboundGuardListener` — aman berdampingan dengan **Slimefun4**, **AuraSkills 2.x**, **Grave/DeathChest**, **Vault**, dan **WorldGuard**.
  - Seluruh item ikan memakai base material `NAUTILUS_SHELL` agar kebal dari mesin/resep makanan & kertas Slimefun maupun Villager Fisherman.

---

## Persyaratan Server

- **Server Software:** Purpur / Paper / Pufferfish / Leaf **`1.21.3 – 1.21.11+`** *(rekomendasi: `1.21.4 – 1.21.11`)*
- **Java Runtime:** Java **21+**
- **Database:** MySQL **8.x** (wajib — seluruh query berjalan 100% asynchronous via HikariCP)
- **Soft-Depends (Opsional & Modular):** `ItemsAdder`, `Geyser-Spigot` + `floodgate`, `Vault`, `PlaceholderAPI`, `WorldGuard`, `AuraSkills`, `Nexo`, `Oraxen`, `MythicMobs`, `BetonQuest`

---

## Build & Instalasi

```powershell
# Build Fat JAR (ShadowJar)
.\gradlew.bat shadowJar
```

Hasil build: `build/libs/GukGukCraft-CustomFishing-1.0.0.jar`

1. Salin `GukGukCraft-CustomFishing-1.0.0.jar` ke folder `plugins/` server.
2. Start server 1× untuk men-generate folder `plugins/GukGukCraft-CustomFishing/`.
3. Konfigurasikan koneksi MySQL di `plugins/GukGukCraft-CustomFishing/config.yml`, lalu restart server.
4. *(Opsional ItemsAdder)* Salin isi folder `resourcepack/itemsadder/contents/ggfish/` ke `plugins/ItemsAdder/contents/ggfish/`, lalu jalankan `/iazip`.

---

## Command & Permission

Command dan tabel database tetap memakai prefix ringkas `/fish`, `/ggfish`, `ggfish.*`, `%ggfish_*%`, dan `gf_*`:

- `/fish` (`ggfish.use`) — Membuka Hub, Rig Workbench, Fish Net, Bait Bag, Forecast, Bestiary, Missions, Profile, & Settings.
- `/ggfish` (`ggfish.admin`) — Reload config, debug zona/profil, kelola event, NPC GUI, anti-macro, serta manajemen data pemain.
- `ggfish.admin.alerts` — Menerima notifikasi alert anti-macro staff.
- `ggfish.antimacro.bypass` *(default: `false`)* — Bypass pengecekan anti-macro otomatis.

---

**Author:** Ardgin (GukGukCraft)
