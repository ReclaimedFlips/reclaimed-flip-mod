# Reclaimed Flip 0.8.58 • Private test

This build has no endorsement from Hypixel. Hypixel says to assume modifications outside its permitted categories are disallowed. The guide is off by default. Keep it off on Hypixel unless you have confirmed permission. All trades are manual.

- https://support.hypixel.net/hc/en-us/articles/6472550754962-Hypixel-Allowed-Modifications
- https://support.hypixel.net/hc/en-us/articles/4508088842898-Hypixel-SkyBlock-Rules

## Day one • Offline checks

Build the Fabric project with the Java version required by Minecraft 26.3. Run bash checks/verify.sh from the source root with Gradle dependencies cached. SellGuideChecks exercises simulated claims, holds, a profitable quote, a loss, a changed price and an expired request. It does not connect to Minecraft.

## Day two • Menu checks in an authorized test environment

1. Keep a copy of the previous JAR. Install only one version. Use the shared Reclaimed Flip configuration. In /rm > Profit enable Tracker and Selling > Purchases. Enable the listing display and listing quotes. Start a Coach plan with Bazaar enabled.
2. In /rm coach > Orders enable Sell guide. Leave order reminders enabled for remaining order tracking. The guide switch persists locally.
3. Choose a direct Bazaar flip. Open Steps and Reserve before entering an order. Use one order for the exact batch size and no competing same-item orders. Avoid old inventory of that item. Guide matching starts at reservation and needs the English order setup and claim receipts in the same session.
4. Example with simulated data only. For 256 units at 1,000 coins, claim 64. Expect 64/256 claimed, 192 unclaimed, 64,000 invested and 192,000 reserved. Earned profit should stay unchanged. Open Your Bazaar Orders to refresh actual fill progress. An unclaimed unit may already have filled.
5. Open the product through Bazaar, choose Create Sell Offer and manually enter just the quantity you intend to list. At the price screen, the guide estimates the tracked, unlisted quantity. It cannot verify your typed quantity. Green outlines the matching Best Offer -0.1 option only if the visible price agrees with the listing quote and estimated net is positive after tax. Red means wait. Yellow or no outline means check manually. Verify quantity, fees and total. Never rely on an outline to confirm an order.
6. Simulate another 128 claimed, then 64. Remaining reservation should be 64,000, then zero. A sell offer setup reduces the tracked unlisted count. Profit belongs to matched sales, never mere claims.
7. Check an expired quote, changed menu text and missing price. No green outline should appear. At high GUI scales the guide may simplify or suppress the outline. If detection fails, record the exact English menu title, hovered option lore and matching chat lines with personal details hidden.

## Limits and rollback

This is a same-session direct Bazaar test. It excludes crafting, co-op matching, auction items and unattended trades. A listing request older than 15 seconds cannot light the slot. This age measures the local request, not upstream market age. Quotes can move at any moment.

Changing profile, disconnecting, pausing, resetting cash or toggling the guide clears the live match. Existing budget holds can remain. After cancellation, missed receipts or a restart, verify active orders and manually reconcile holds in Budget. Never release coins still committed to an order.

Disable Sell guide in Orders to stop guidance. Close Minecraft before swapping back to the previous JAR.
