# Reclaimed Flip mod

Reclaimed Flip is a free, unofficial Fabric client mod for Hypixel SkyBlock. It shows Bazaar alerts and optional Auction House alerts in chat, and tracks Bazaar trades on your computer.

> Reclaimed Flip is an unofficial fan project. Review [Hypixel's Allowed Modifications policy](https://support.hypixel.net/hc/en-us/articles/6472550754962-Hypixel-Allowed-Modifications) before using the mod.

## Install

1. Install [Fabric Loader](https://fabricmc.net/use/) and [Fabric API](https://modrinth.com/mod/fabric-api) for Minecraft Java **26.3**.
2. Download the current Fabric JAR from [reclaimedflip.com](https://reclaimedflip.com/#get), or check [GitHub Releases](https://github.com/ReclaimedFlips/reclaimed-flip-mod/releases) for the matching version.
3. Close Minecraft, replace the old Reclaimed Flip JAR in the `mods` folder, then relaunch.
4. Open `/rm menu` and set your **Purse**. Auction House chat alerts start off. Open **Auctions** to enable **Buy It Now** or **Auction crafts**.

Use `/rm alerts` to open the **Alerts** tab directly.

Use `/rm diagnostics` for a private Auction House BIN alert report. It shows when
the feed last replied and counts how many BINs your mod displayed or skipped in
this connection. When the shared server provides them, it also shows the latest
full-snapshot counts and common server rejection reasons. Your local filter
settings and counters stay on your device.

Use `/rm blocks` to open **Blocked items**. Click **Copy to share** to send the full list in Discord or a text file. To use someone else's list, copy its text, open `/rm blocks`, and click **Import list**. Importing adds new rules to your current list and skips duplicates.

To filter Auction House builds, choose **Add block** and **Block modifier / build**. Use one rule per line. Conditions on the same line all have to match.

| Rule | Hides |
| --- | --- |
| `#PET with:rarity:legendary` | Legendary pets |
| `#PET;BLACK_CAT with:rarity:mythic` | Mythic Black Cats |
| `#HYPERION with:recomb:no with:stars:1-5` | Unrecombined Hyperions with 1 to 5 stars |

Hover over a BIN alert to see the build details that were available to the mod.

## What it reads and sends

- **Prices and alerts.** The mod requests the alert feed and prices from `reclaimedflip.com` by default. Search sends the item query. Item tooltips send the item name and, for gear price lookups, the item ID and supported price modifiers such as stars, enchants, and gemstones. Pet listing quotes send species, rarity, experience, held item, skin, and candy usage. Auction prices can include a hash of the displayed item’s UUID so the server can skip that same listing when showing a competing BIN. If you saved a mod key, the listing panel uses the key, your Minecraft UUID, and that item’s UUID to look up what you paid. Price requests include no inventory contents or Hypixel API key. The Stats tab and `/rm stats` send your Minecraft UUID to look up verified auction stats. When configured for a self-hosted Reclaimed Flip server, the mod uses that server for these requests and sends it the settings commands you enter.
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
- **Auction profit** includes locally tracked BIN purchases matched by item name when you claim a sale. Saved purchase costs carry forward to later sessions. Sales without a known cost show separately. If you link Minecraft, save your mod key, and enable **Verified auction sync**, the mod sends your Minecraft UUID, session start, and existing mod key to read sales matched by the server to the exact item. The HUD uses one auction total at a time. A recent BIN purchase can also show its receipt price in the listing panel.
- **Auction history** uses `/rm auctionhistory` for all-time matched profit and the latest recorded purchases and sales on your linked account. It includes sales completed while you were offline. Use `/rm auctionhistory 2` for older receipts.
- **New session** resets the displayed session totals. Bazaar session sharing is a separate setting.
