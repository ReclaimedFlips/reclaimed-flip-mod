# Reclaimed Flip 0.8.54 • Profit Coach preview

Use a separate Minecraft Java 26.3 Fabric instance for testing with Fabric API and one Reclaimed Flip JAR. Keep your previous JAR and back up your config directory. The coach is off until you start it.

## Start

1. On Hypixel, open /rm → Profit. Turn Tracker on and choose Selling → Purchases. Enable the HUD to see progress outside the menu.
2. Open /rm goal or /rm → Tools → Profit Coach. Enter the net target, cash available now excluding purchases and pending orders, and hours available today. For example, 200m, 150m and 6 hours means 33.33M/hour from zero. It does not predict that you can earn it.
3. Choose markets, risk and learning. Careful reserves 30% and allows 10% per idea. Balanced reserves 20% and allows 20%. Flexible reserves 10% and allows 30%. A lower configured purse further limits the cost per suggestion. Spending limits also account for open purchases recorded after setting cash, daily losses and manual reservations. The mod cannot read your actual free balance, unknown costs or pending orders. Verify these before trading.
4. Select Start plan. Steps shows the shopping list or trade instructions. Skip hides that item for that method for 15 minutes. Reserve only sets coins aside in the planner. Use Budget to release after the purchase is tracked or an order is cancelled. Reservations persist overnight. Pause stops suggestions and time tracking.

## Upgrading

An existing plan needs a starting cash balance. Open /rm goal and choose Set cash. Enter available coins before the safety reserve and any manual holds. Release any holds that duplicate orders you already deducted. Budget → Set cash lets you correct the balance later. Older receipts stay in Portfolio. The coach replaces the session HUD while active. Pause restores the session HUD. Your pace uses profit changes during the plan and appears after five minutes.

## What counts

Today's net comes from matched local Bazaar, crafting and auction receipts since local midnight, even if you started the plan later. Estimates, manual profits and website totals are excluded. Missing receipts, multiple profiles using one installation, name-based matching, transfers and upgrades can distort results. A session reset does not reset today's goal. The timer runs while connected to Hypixel with the coach and purchase tracking on, including idle time. It saves about every 30 seconds. The active time budget ends at local midnight or the configured hours, whichever comes first. A new local day resets progress and time.

## Learning and privacy

Results displays 30 calendar days of local trading history. After three matched sales, the ranking uses the share of profitable sales for each method and item, weighted toward neutral for small samples. A net loss penalizes the score even if many sales were positive. Learn off disables this adjustment. It never changes budget limits. These are observed trade results, including trades you chose independently. They do not measure order fills or prove that following a suggestion caused the profit.

Export CSV writes config/rf-coach.csv locally. The file contains method totals and ranking factors only. You decide whether to share it. Coach reads public quote feeds without sending your goal, holdings or history. Existing optional sharing settings are separate. Settings live in config/rf-goal.json. The existing receipt log is config/reclaimedmarket-bazaar-log.tsv.

## Limits

Recommendations are advisory. Check market depth, fees, upgrades, unlocks and prices in game. Prices can move before a fill. Plain single-copy auctions only. Craft steps use the quoted route. Forge uses bundled recipe data plus fresh Bazaar inputs and instant sale quotes, with base times. Kat uses the quoted level, materials and coin fee. Check slots and time before starting. Forge and Kat do not have dedicated receipt matching, so upgrade costs and results may be missing or misclassified. They are off by default. This preview does not place orders, bid, craft or guarantee profits.

## 0.8.43 craft routes

New plans start in Beginner. For an existing plan, open /rm goal → Edit goal → Mode → Beginner → Save plan. The old Craft switch maps to all three craft destinations on upgrade. The Bazaar and Auction buttons under Other methods control direct flips independently.

Beginner selects Bazaar ingredients and Bazaar sell offers only, with Careful risk. It reserves 30% of the cash you set and limits each suggestion to 10% of that cash. It keeps your profit and confidence filters. A 500k profit floor can exclude most single crafts. If nothing qualifies, Coach waits.

Use Steps for the quoted ingredient quantities, the order of crafts and the planned sale. A buy order must fill before you craft. Insta-Buy takes current offers and can cost more than a buy order. Check each line. For a Bazaar offer, recheck the break-even price after tax. Selling instantly can erase the margin. AH BIN uses plain listings and recent sales, with estimated fees. Check recipe unlocks, competing listings and your actual costs in game. These are estimates for one recipe batch. There is no automatic buying, crafting or selling.

## 0.8.44 beta • Personal Bazaar orders

Start a plan with /rm goal and enable tracking, matching and the HUD.
Open Your Bazaar Orders for a few seconds. Use /rm orders or the Orders
button on Today. Next order cycles through observations. Snooze lasts
5 minutes. Dismiss lasts until a changed fill count or a new observation
after removal. Alerts appear for 30 seconds on the movable coach HUD.

The mod reads recognizable setup and completion messages and the visible
personal orders page. Co-op screens and indistinguishable duplicates on
a page are skipped. A stable recognized page replaces the observed list.
Reopen it after fills, claims, cancellations and page changes. Clear with
/rm orders clear if something is out of date. Results are session-only.
No progress seen means no observed change. It does not prove zero fills.

The optional coach checks a public Bazaar list every 30 seconds while orders
are tracked. The request contains no order details. Missing products and
old prices get no repricing advice. Undercuts use distinct fresh snapshots
and actual top bids or asks. The estimated net uses local matched cost for
sells and proposed buy and sell prices for buys, with the feed tax.
Prices, quantities, extra fees and cost basis need manual verification.
No trade actions. Auction House monitoring is outside this beta.

/rm orders set 10 3 0.5 100000 5
Minutes without observed progress, consecutive checks, minimum gap in
percent, minimum estimated coins for repricing, cooldown in minutes.
The profit threshold does not hide stalled orders. Use /rm orders off or
on. Preferences persist across restarts. Reminders clear on disconnect
or stopping the coach. Clear them manually when switching profiles.

## 0.8.45 beginner setup

1. Open /rm and select Profit. Turn Tracker on, set Selling to Purchases and enable Panel on screen.
2. Type /rm goal. Enter your profit goal, free coins and hours. For example, enter 1m, 20m and 2. Use your actual available coins. Exclude purchases and money committed to pending orders.
3. Choose Start plan for Bazaar crafting with sell offers. Careful keeps 30% aside and limits a suggestion to 10% of starting cash or less. All methods are visible on the plan screen. Existing configured plans keep their settings.
4. Select Steps, verify the recipe, prices and fees, then manually place orders. Reserve only puts a hold in the planner. Release holds in Budget after a tracked purchase or cancellation.
5. Open Your Bazaar Orders to refresh fills. Use /rm orders for reminders. The Orders screen shows current thresholds when no orders are selected.

When there is no suggestion, Today shows the most common first reason among current candidates. The best filtered estimate is the highest estimate that reached and failed that market's profit check. Other rules can still exclude it. No minimum or safety limit is lowered. The public feed may already exclude some trades. If no fresh candidates reach the planner, wait for the next check. Choose Quick guide for a refresher.

Reminder preferences are saved in config/rf-goal.json.orders.json on this installation. To restore the original thresholds use /rm orders set 10 3 0.5 100000 5 and /rm orders on. Order observations, snoozes and dismissals remain temporary.

## Kat upgrades in 0.8.46

Check the starting rarity before you buy. Track Kat reserves the quoted cost locally and pauses all other Kat suggestions until Budget > End Kat. Use End Kat after pickup or cancellation. Other methods can still qualify within the remaining budget. The slot persists on this installation across restarts and plan edits. The mod cannot detect your actual Kat slot or perform any upgrade. Skipping does not occupy the slot. Older generic holds have no method recorded and cannot be automatically identified as Kat.

## 0.8.47 • Previous manual unlocks (craft setup replaced in 0.8.48)

Start a plan and open Unlocks from Today. Tap Off to confirm only markets, recipes and upgrades available on your current profile. Wait for quotes and use Next to see more options. A craft needs each recipe in its chain. Forge requires confirming the indicated HOTM tier and recipe. For Kat, check the exact pet upgrade in game before enabling it. The Legendary to Mythic Rabbit requires Taming 25. Other Kat requirements may be unavailable. Leave any uncertain entry off.

Only options that pass the other plan filters appear for review alongside market access. Revisit Unlocks as prices change. Back returns to Today. Choose your current profile under Unlocks. This is a manual checklist, with no Hypixel account or skill lookup. The Coach cannot guarantee market availability, order fills, inventory space or a free Forge slot. Regular alerts outside Coach are unchanged.

## Collections

Start a plan with /rm goal and confirm the markets you can trade on under Unlocks. While connected to Hypixel on the shared setup, open the SkyBlock Collections menu and open a category like Fishing. A banner on a recognized page counts distinct levels stored from that page this session. The number is not a claim that all levels were detected. If no levels are read or the banner never appears, use the manual option below. The mod reads recognized English category screens locally. Return to Unlocks to see how many levels were recognized. No profile key or account link is required.

Unlocks > Collections shows the collections for otherwise eligible crafts. Tap Set or the tier to enter your current level if it was missed. One level covers all matched recipes in that collection. Every required craft step is checked. A direct Bazaar trade needs no crafting unlock. Choose Profile when switching profiles. Disconnecting clears active levels and confirmations from memory. Named profiles retain saved collection levels on disk.

Precursor Apparatus is explicitly treated as free based on player confirmation. When Coach cannot verify a recipe through collections, it hides flips that require it. You may skip Manual checks. If you know you can craft an item on this profile, open Slayer recipes or Manual checks and select I can craft. Undo removes your confirmation. Other trade filters still apply. Absence from the public reward list alone does not prove that a recipe is free. This is a snapshot and can't verify every extra condition or live game change.

The offline mapping uses exact unique name matches between Hypixel's public /v2/resources/skyblock/collections recipe rewards and /v2/resources/skyblock/items. To regenerate, run python3 tools/catalog.py collections.json items.json with both public responses saved locally. No API requests are made by this feature.

## Standard crafting steps

Coach skips recipe confirmation for ordinary melon blocks, bowls, oak planks, sticks, chests, paper, books, sugar, coal blocks, iron blocks, gold nuggets, snow blocks, blaze powder, magma cream, leather from rabbit hide, jukeboxes and glistering melon slices. The recipe list uses exact item IDs. Explicit collection tiers take priority. Every other step in the same plan still needs its own unlock check.

## 0.8.52 profiles and gemstones

Check /rm goal > Unlocks > Profile before scanning. The mod recognizes the English system line “You are playing on profile: Apple” and uses the profile name for this Minecraft account. If it misses the line, enter the profile name once or select a saved name. Check the displayed name after switching. Selecting a saved profile loads its saved levels. A new name selected manually can keep levels scanned in the current unnamed session. Reset clears levels on the selected profile after confirmation. Reset if you delete and recreate a profile with the same name.

Visit your Mining Collection to update Gemstone levels. The 12 gemstone types use II for Flawed, V for Fine, IX for Flawless and X for Perfect. Perfect still requires separate Forge access. Slayer unlocks are independent. As of 0.8.53, market access, Forge and manual Kat confirmations remain session-specific. Manual craft confirmations save with a named profile. Plans, budget and receipts are still installation-wide.

## 0.8.53 unlocks

Open /rm coach (also /rm goal). Start a plan and choose Unlocks. For profile storage choose Save to profile, enter your current SkyBlock profile name or select the correct saved profile. An unnamed session saves to a local draft. Selecting a name manually while a draft is active adds its unlocks to that profile. Reset clears the active profile's levels, recipe confirmations and Taming. Verify the profile after switching.

The overview groups all categories. Edit goal controls which methods can supply suggestions. Slayer recipes and Manual checks list relevant unverified recipes plus previous confirmations. The Slayer grouping uses public item metadata and selected Slayer materials. A use requirement does not establish a crafting unlock. Confirm only recipes you have unlocked. Undo removes that confirmation. Confirmations from a previous build that were never saved must be entered once.

With a plan active on the shared server, open Your Skills. Check Unlocks > Kat for the Taming level read from the visible English skill title. A known Taming level determines eligibility for Legendary to Mythic Rabbit (25). Other upgrades still need manual confirmation until thresholds are verified. No actions are performed for you. /rm bazaar opens Bazaar settings and /rm alerts opens Alerts settings.

## 0.8.54 Maddox beta

On Hypixel with the shared setup, select a named profile in /rm coach > Unlocks. Open a Slayer boss at Maddox. The Boss Leveling Rewards tooltip gives your current level. Open the Slayer LVL Rewards menu to read supported English reward entries. A level by itself never confirms a craft. The reader needs an explicit claimed or unlocked marker and an unambiguous recipe name on the same level icon. Unknown lines, previews and unsupported reward formats are skipped. No clicking or claiming is automated.

Check /rm coach > Unlocks > Slayer recipes for levels and confirmations. A count shows recognized recipes on the page, including previously seen ones. Manual confirmation is available for eligible candidates. Undo removes a confirmation, but a later scan of that claimed reward may add it again. Only a named profile saves data between connections.

## 0.8.55 Recipe checks

Open Fishing Collection in SkyBlock to sync Sponge. In Coach > Unlocks > Collections, Fishing > Sponge shows your tier on the button. Enchanted Sponge needs Sponge III and Enchanted Wet Sponge needs Sponge VII. You may see both tiers when different flips need them.

Manual checks lists recipes Coach cannot verify automatically outside the Slayer list. Check your SkyBlock Recipe Book before confirming. Skip anything uncertain and Coach will hide flips that need it. Older confirmations for mapped and free recipes no longer appear here.

## 0.8.56 Plan and unlock saving

Enter Daily Profit Goal, Flipping Budget and Hours to Play. Amounts accept K, M and B, including 1.5B. Exclude coins already committed to orders. Use Start plan or Save plan to keep the plan, methods, risk and learning settings. These settings remain shared across profiles on this installation.

Unlocks save automatically per Minecraft account. Bazaar, Auction House, Forge, Kat, collections, Taming, Slayer levels and confirmed recipes are included. Check the profile name on Unlocks. If the game message was missed, open Profile and choose the correct name. No profile is inferred from the last login.

To recover unnamed progress, open Profile and select the dated draft. Verify the unlocks, then select your matching profile to merge them. Draft levels replace matching saved levels and enabled choices are added. Picking a different named profile from a named profile keeps their data separate. Opening a profile automatically from the game message leaves unassigned drafts available separately.

## 0.8.57 Multiple flip suggestions

Today lists up to five distinct items in Coach rank order. Each passes your individual filters and fits alongside the others within your spendable budget. Only one Kat upgrade can appear. Estimated profit assumes every trade completes at the quoted prices. The total only includes suggestions on screen. It excludes open purchases and reserved items.

Open Steps on a row to see the method and instructions. Reserve holds coins locally. Skip 15m hides that route. Either choice refreshes the list. Use Budget to release a hold when your purchase is tracked or you cancel it. Check actual order slots, Forge capacity and current prices in game.

## 0.8.58 Optional sell guide

See SELL-GUIDE-TEST.md for the private test procedure. Enable the guide before reserving a direct Bazaar flip. For matched claims, the budget hold shrinks as claimed inventory is tracked. Keep the remaining hold while the order is open. Manual trades only.

## 0.8.59 Plan settings and craft batches

All methods stay visible in Edit goal. Beginner resets methods to Craft to Bazaar sell offers and risk to Careful. Change any selections before saving. Plan goal shows a snapshot of eligible Bazaar crafts for a matching plan or a labeled example using 5% net per position. A round completes all displayed positions once. Select a pace or a stretch goal and save the plan. Actual fills and profit can vary.

Auto uses 5% of the per-flip limit rounded down to whole coins, from 1 to 250K, as the minimum estimated net profit for Bazaar trades and Bazaar crafts sold on the Bazaar. Switch to 250K+ to keep the previous minimum. Other methods retain the 250K minimum. Higher personal filters still apply. Bazaar craft outputs need at least 175K purchases over the previous week. This is an average of 25K per day. Coach prioritizes these qualifying crafts. AH crafts remain opt-in and use their own comparable sales checks. Direct Bazaar batches and Bazaar craft output batches can reach 4,096 units, capped at a tenth of average hourly volume. Always check market depth for the full quantity. Craft steps use whole repeats of the original recipe.

Recognized sell offer setup receipts hide the matching item across Coach routes for the current session. The next eligible suggestion can take its place. A listing does not count as realized profit. Check holds separately under Budget and verify order status on reconnect.

## 0.8.60 Choosing a mode

Open /rm coach > Edit goal. Click Mode to open the selector. Beginner selects Bazaar crafting with sell offers and Careful risk. Custom lets you choose your methods and risk. Changing a method or risk directly also selects Custom. Switching back to Custom in the same edit restores your previous selections. Choose Save plan or Start plan to keep the settings. Back returns to editing. Cancel discards changes to an existing plan.
