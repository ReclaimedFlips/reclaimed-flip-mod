# Reclaimed Flip 0.8.43 • Profit Coach preview

Use a separate Minecraft Java 26.3 Fabric instance for testing with Fabric API and one Reclaimed Flip JAR. Keep your previous JAR and back up your config directory. The coach is off until you start it.

## Start

1. On Hypixel, open /rm → Profit. Turn Tracker on and choose Selling → Purchases. Enable the HUD to see progress outside the menu.
2. Open /rm goal or /rm → Tools → Profit Coach. Enter the net target, cash available now excluding purchases and pending orders, and hours available today. For example, 200m, 150m and 6 hours means 33.33M/hour from zero. It does not predict that you can earn it.
3. Choose markets, risk and learning. Careful reserves 30% and allows 10% per idea. Balanced reserves 20% and allows 20%. Flexible reserves 10% and allows 30%. A lower configured purse further limits the cost per suggestion. Spending limits also account for open purchases recorded after setting cash, daily losses and manual reservations. The mod cannot read your actual free balance, unknown costs or pending orders. Verify these before trading.
4. Select Start plan. View steps shows the shopping list or trade instructions. Skip hides that item for that method for 15 minutes. Reserve only sets coins aside in the planner. Use Budget to release after the purchase is tracked or an order is cancelled. Reservations persist overnight. Pause stops suggestions and time tracking.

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

New plans start in Beginner. For an existing plan, open /rm goal → Edit goal → Beginner → Save plan. The old Craft switch maps to all three craft destinations on upgrade. The Bazaar and Auction buttons under Other methods control direct flips independently.

Beginner selects Bazaar ingredients and Bazaar sell offers only, with Careful risk. It reserves 30% of the cash you set and limits each suggestion to 10% of that cash. It keeps your profit and confidence filters. A 500k profit floor can exclude most single crafts. If nothing qualifies, Coach waits.

Use View steps for the quoted ingredient quantities, the order of crafts and the planned sale. A buy order must fill before you craft. Insta-Buy takes current offers and can cost more than a buy order. Check each line. For a Bazaar offer, recheck the break-even price after tax. Selling instantly can erase the margin. AH BIN uses plain listings and recent sales, with estimated fees. Check recipe unlocks, competing listings and your actual costs in game. These are estimates for one recipe batch. There is no automatic buying, crafting or selling.
