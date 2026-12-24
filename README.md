# Reclaimed Flip mod

## v0.8.61 tester beta

Open /rm coach → Edit goal → Plan goal for adaptive Bazaar minimums, batch sizing and stretch targets. Unknown commands now point to help. See PROFIT-COACH.md.

## Earlier v0.8.60 beta

[Release notes and JAR verification](RELEASE-0.8.60.md) · [Privacy and network access](PRIVACY.md) · [Coach guide](PROFIT-COACH.md)

Open `/rm coach` → Edit goal → Mode to switch between Beginner and Custom. See the release notes for changes since v0.8.43, known limitations and testing priorities.

### Build and verify

Use JDK 25. Run `./gradlew build` on Linux or `.\gradlew.bat build` in Windows PowerShell. Run `bash checks/verify.sh` on Linux with the JDK on PATH to run the offline suites and write the JAR checksum. The build workflow runs these steps on GitHub Actions. Compare the JAR in build/libs with the release digest.

## Earlier changes

0.8.54 beta reads visible Maddox Boss Leveling Rewards and recognizes supported claimed recipe lines. See PROFIT-COACH.md.
0.8.53 beta adds saved recipe confirmations, Slayer recipes, Skills menu Taming detection and a single Unlocks overview. Use /rm coach, /rm bazaar or /rm alerts.
0.8.52 beta saves collection levels per Minecraft account and named SkyBlock profile. Mining now covers Flawed through Perfect gemstones.
0.8.51 beta skips manual confirmation for 17 standard Minecraft recipe outputs. Collection requirements still take priority.
0.8.50 beta clarifies optional recipe confirmations. Unconfirmed recipes stay hidden from Coach.
0.8.49 beta displays local collection scan feedback while a recognized category menu is open.
0.8.48 beta reads visible collection tiers for the Coach. See [collection setup](PROFIT-COACH.md#collections).
0.8.47 beta adds manual Coach unlock checks. Open /rm goal > Unlocks each session before expecting recommendations.
0.8.46 beta shows Kat rarities and adds one locally tracked Kat slot.
0.8.45 beta simplifies the first plan, explains missing suggestions and saves reminder preferences locally. See the [quick guide](PROFIT-COACH.md).
0.8.44 beta adds personal Bazaar order reminders. See [setup](PROFIT-COACH.md).
New plans in 0.8.43 start with Bazaar ingredients → craft → Bazaar sell offer. Existing plans can switch with /rm goal → Edit goal → Mode → Beginner → Save plan.
 
[Privacy, UUID shortcuts and download verification](PRIVACY.md)

[Profit Coach preview and quick start](PROFIT-COACH.md)

Reclaimed Flip is a free, unofficial Fabric client mod for Hypixel SkyBlock. It shows Bazaar alerts and optional Auction House alerts in chat, and tracks Bazaar trades on your computer.

> Reclaimed Flip is an unofficial fan project. Review [Hypixel's Allowed Modifications policy](https://support.hypixel.net/hc/en-us/articles/6472550754962-Hypixel-Allowed-Modifications) before using the mod.

## Install

1. Install [Fabric Loader](https://fabricmc.net/use/) and [Fabric API](https://modrinth.com/mod/fabric-api) for Minecraft Java **26.3**.
2. Download the current Fabric JAR from [reclaimedflip.com](https://reclaimedflip.com/#get), or check [GitHub Releases](https://github.com/ReclaimedFlips/reclaimed-flip-mod/releases) for the matching version.
3. Close Minecraft, replace the old Reclaimed Flip JAR in the `mods` folder, then relaunch.
4. Open `/rm menu` and set your **Purse**. Auction House chat alerts start off. Open **Auctions** to enable **Buy It Now** or **Auction crafts**.

Use `/rm alerts` to open the **Alerts** tab directly.

Use `/rm blocks` to open **Blocked items**. Click **Copy to share** to send the full list in Discord or a text file. To use someone else's list, copy its text, open `/rm blocks`, and click **Import list**. Importing adds new rules to your current list and skips duplicates.

## What it reads and sends

- **Prices and alerts.** The mod requests the alert feed and prices from `reclaimedflip.com` by default. Search sends the item query. Item tooltips send the item name and, for gear price lookups, the item ID and supported price modifiers such as stars, enchants, and gemstones. Auction prices can include a hash of the displayed item’s UUID so the server can skip that same listing when showing a competing BIN. If you saved a mod key, the listing panel uses the key, your Minecraft UUID, and that item’s UUID to look up what you paid. Price requests use selected item data. See PRIVACY.md for details. The Stats tab and `/rm stats` send your Minecraft UUID to look up verified auction stats. When configured for a self-hosted Reclaimed Flip server, the mod uses that server for these requests and sends it the settings commands you enter.
- **Bazaar tracker.** The tracker matches sell-offer claims against recorded buys. Instant sells count only for unused stock from buy orders you claimed in the current session. In **Profit → Selling**, choose **Other stock** before selling minion or farm stock to keep those sales separate from purchased stock. The trade log, open purchases, and settings are stored locally.
- **Optional session sharing.** Sharing starts off. If you turn it on and add a mod key, the mod sends the session ID, matched flip profit, matched flip count, and session duration. It uses the mod key to associate the report with your Reclaimed Flip account. The public leaderboard includes matched Bazaar trades and automatically tracked craft sales. You can opt into it separately on the account page.
- **Clicks and commands.** With **Click to open** selected, open chat and left-click an alert to open the Auction House listing, Bazaar product, or Auction House search on Hypixel. Each click sends a single command to open the matching view. **Fill command** puts the command in your chat box for you to submit. **Open page** opens the website. In Options → Controls → Key Binds → Reclaimed Flip, you can assign **Open latest auction alert**. On Hypixel, a press sends one `/viewauction` request for the latest listing alert shown in this connection.

## Update notices

While connected to Hypixel, the mod periodically checks the public GitHub releases
for a newer installable JAR. If your mod is outdated, each Hypixel connection shows
your installed version, the latest version, and a link to Reclaimed Flips Discord in chat.

## Report a problem

Open a [GitHub issue](https://github.com/ReclaimedFlips/reclaimed-flip-mod/issues) with your Minecraft and mod versions, what you did, and what you expected. Remove account information and mod keys from logs or screenshots.

## License

The source is available for inspection under the terms in [LICENSE](LICENSE).

## Session profit

Open `/rm menu` → **Profit → Session totals**.

- **Craft** tracks Hypixel's `/craft` grid and Quick Craft by observing the output and ingredients confirmed by the server. Supercraft uses Hypixel's chat receipt and the matching catalog recipe. Craft profit appears after a tracked Bazaar or Auction House sale when all ingredient purchase costs are available. The ledger stays on your device and unsold tracked output carries forward.
- **Auction** is optional. Link your Minecraft account on Reclaimed Flip, save your website mod key in **Profit**, and turn on **Auction tracking**. While on Hypixel, the mod sends the account's Minecraft UUID, the session start, and the existing mod key to Reclaimed Flip to read sales matched to the tracked purchase of the same item. Sales with no matching cost show separately. A recent BIN purchase can also show its chat receipt price in the listing panel before it reaches the server.
- **Auction history** uses `/rm auctionhistory` for all-time matched profit and the latest recorded purchases and sales on your linked account. It includes sales completed while you were offline. Use `/rm auctionhistory 2` for older receipts.
- **New session** resets the displayed session totals. Bazaar session sharing is a separate setting.

## 0.8.39 preview

Open /rm and choose Tools, or type /rm tools for help.

* /rm portfolio 1 opens searchable purchases at recorded cost. Filter by market or change the sort order. /rm history shows matched profits from the local receipt log by calendar day, trailing 7 and 30 calendar days, and lifetime. The log covers this installation and can mix accounts. Missed transfers or sales, reused item names and omitted fees affect estimates. For linked auction receipts use /rm auctionhistory.
* /rm check Enchanted Leather checks base market depth and pricing signals. For tracked Bazaar stock it also estimates unrealized profit at the top bid after tax, before slippage. This is not an exact quote for upgraded items. The alert confidence score is a ranking, not a probability. A margin of 50% or more triggers an extra warning.
* /rm craft Greater Backpack uses the website Craft Routes update. It counts recipe inputs in the main inventory and hotbar by ID. Check upgrades and unlocks. It does not count sacks, storage or substitute owned intermediate items. Quoted costs can change.
* /rm watch below 20k Absolute Ender Pearl checks instant buy. /rm watch above 25k Absolute Ender Pearl checks instant sell before tax. Up to five local watches poll roughly once per minute on Hypixel with alerts enabled. /rm watch lists them. /rm unwatch 1 removes one. An alert re-arms after a fresh nonmatching price or restart.
* /rm sniper 90 limits regular bid alerts to the last 90 seconds. Choose 30–600 seconds on the shared server. Set a purse and enable alerts. /rm sniper off turns bid alerts off. Check the actual bid and time remaining in-game. This never bids for you.
* /rm sounds on or off controls profit tones. Break-even estimates use standard BIN fees, excluding duration, event adjustments and relisting costs. Check each fee before selling.

This is a preview build. Test on a separate instance and back up the local log before switching versions. Hypixel does not endorse this project.
