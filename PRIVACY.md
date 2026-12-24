# Reclaimed Flip 0.8.60 | Privacy and file verification

Open **/rm privacy** or **Tools → Privacy**. These switches control individual features. They do not disconnect market feeds or update checks. Turning a switch off stops future requests for that feature. An in-flight request may finish.

## What the UUID shortcut does

Hover an item in a Hypixel inventory or container with an empty cursor. Press **U** to replace your clipboard with the item UUID. The ID is hidden in the confirmation. Your operating system may retain or sync clipboard history. To show the full ID in tooltips, turn on **Show item UUID**. Leave this off when streaming. Rebind the keyboard shortcut under Options → Controls → Key Binds → Reclaimed Flip if another mod uses U.

**Shift + U** compares that UUID with other active slots in the current menu, including player slots. A menu can display copies of one item. A match deserves a second look. No match says nothing about other players or past listings. A missing UUID leaves your clipboard unchanged. No inventory click or purchase is automated.

**SkyCofl sale history** starts off. If enabled, Shift + U also requests the hovered item's recorded sales directly from [SkyCofl](https://sky.coflnet.com/data). The request includes the item UUID in the URL and a mod version header. The server sees your IP. The lookup sends no mod key, player ID, or other slots. Ordinary hovering can still request item prices separately. The check counts distinct auction IDs and flags identical sale times for review. It cannot verify ownership, detect every overlapping listing, or certify an item. It does not consult the separate VPS audit index. Review [SkyCofl's API conditions](https://sky.coflnet.com/wiki/api#attribution) before distributing commercially.

## Where data goes

- **Market features** request alerts, prices, recipe data and item searches from reclaimedflip.com by default. Market tooltips can send an item name or selected item attributes including enchants and upgrades. Self-hosted configurations direct market requests and settings commands to the configured server. A server receiving a request can see your IP and log queries.
- **Listing quotes** can send item attributes, quantity and an item fingerprint. With a saved Reclaimed Flip mod key, auction quotes can include the key, item UUID and Minecraft UUID. Disable listing quotes separately from linked auction profit. Stats can also send your Minecraft UUID. Linked profit checks and explicit auction history requests use your player ID and mod key.
- **Session sharing** starts off. With a key and sharing enabled on the shared server, Reclaimed Flip receives session ID, profit, flip count and duration. Account leaderboard settings determine public visibility. Turning sharing off does not erase prior reports.
- **On the PC** the mod reads game messages, item attributes and inventory changes for tracking. Settings, receipts, goals and optional exports are local files. Treat the mod key in config/reclaimedmarket-hud.properties as a secret. Never share your config directory. Import list reads clipboard text on request. Custom-server block imports can send parsed rules to that server.
- **Updates and links** check public releases on api.github.com. Updates are installed manually. Explicit link actions can launch your browser. Selected alert shortcuts can send an in-game command. See README.md for those controls.

## How to verify a download

Compare the JAR's SHA-256 digest to a trusted release or GitHub Actions build for the same version. From PowerShell in the download folder run

    Get-FileHash .\reclaimedmarketalerts-0.8.60.jar -Algorithm SHA256

A match verifies identical bytes. A checksum alone cannot prove safety. Check the source for that release or build it yourself with JDK 25 and gradlew.bat build. In GitHub Actions the build workflow runs checks/verify.sh and saves SHA256SUMS.txt alongside the JAR. Use a trusted source for both. This preview has no independent security certification or Hypixel endorsement.

For source review start in src/main/java/com/reclaimedmarket/alerts. HoverCheck and ItemHistory handle UUIDs. ItemTips and ListingHud construct price requests. AlertsCore, BzHud, ModUpdates and Link handle service requests, reports, updates and browser actions. SettingsScreen handles clipboard imports. Review the mixin package, Gradle files and dependencies as well.

**Order reminders.** The enabled setting and five thresholds persist in config/rf-goal.json.orders.json. This file contains no order details. The separate local trade log still records tracked transactions.

Collection levels and profile names are stored locally in config/rf-collections-<Minecraft UUID>.json per account. This feature does not upload them. Profile identification uses a recognized English game message or the name selected by the player. Reset in Unlocks clears levels for the active profile. To remove every saved name and level on an account, close Minecraft and remove that account's local collections JSON file.

0.8.53 also saves recognized Taming levels and manually confirmed recipe IDs in the same local profile file. No skill menu data is uploaded by this feature.

0.8.54 reads visible English Slayer menu item titles and descriptions locally. Recognized Slayer levels and recipe IDs are stored with the selected local profile. The scanner does not upload menu text.

0.8.56 stores enabled market choices and Forge and Kat confirmations in the same local file. Unassigned unlocks are saved as dated drafts for that Minecraft account. Select a draft and use Reset to clear it.

0.8.58 saves the sell guide toggle locally. The active match is in memory and uses existing local receipts, visible menu labels and the existing listing quote feature. The guide adds no network endpoint or clicks.
