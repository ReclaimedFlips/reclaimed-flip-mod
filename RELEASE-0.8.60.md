# Reclaimed Flip v0.8.60 beta | Profit Coach

Tester build for Minecraft Java 26.3 with Fabric Loader and Fabric API. Back up your settings and replace the previous Reclaimed Flip JAR. Install only **reclaimedmarketalerts-0.8.60.jar** in your mods folder.

## Changes since v0.8.43

- Open `/rm coach` → Edit goal → Mode to choose Beginner or Custom. Use goal offers a planning estimate based on budget and playtime. Your target stays editable.
- Compare up to five flips with separate steps, reservations and skip controls. Estimated profit must reach 250K per batch or your higher filter. Batch sizes can reach 4,096 when volume and budget allow.
- Bazaar craft suggestions prioritize outputs averaging at least 25,000 purchases a day over seven days. Verify quantities, unlocks, current prices, fees and market depth.
- Save unlocks by Minecraft account and SkyBlock profile. Recover unnamed scans from local drafts. Review collections, claimed Slayer recipes, Taming and Kat access. Track one Kat upgrade at a time.
- Review order reminders and partial claims. Recognized sell offers hide matching suggestions. A sale counts toward profit when the tracker can match proceeds to purchases.
- Optional Sell guide for reserved direct Bazaar flips is off by default. Keep it off on Hypixel unless permission is confirmed. See SELL-GUIDE-TEST.md for limitations.
- Use `/rm bazaar`, `/rm alerts` and `/rm privacy` for settings.

## Verify before installing

In PowerShell, from your download folder, run

```powershell
Get-FileHash .\reclaimedmarketalerts-0.8.60.jar -Algorithm SHA256
```

Expected SHA-256

```text
96c4eaea9b0563a431c0ddb895f297879bd7496afc49ed160855ff0f197fc3d7
```

Compare the digest with the GitHub Actions artifact for this release commit. See [source and build instructions](https://github.com/ReclaimedFlips/reclaimed-flip-mod/tree/v0.8.60-beta.1) and [data disclosures](https://github.com/ReclaimedFlips/reclaimed-flip-mod/blob/v0.8.60-beta.1/PRIVACY.md). A matching hash confirms file identity. It cannot prove safety.

The mod reads game messages and visible menus. Market requests and update checks use the network. Some optional features transmit identifiers or trading statistics. Review the privacy controls before use. Never send a mod key, configuration folder or unredacted logs.

This beta passed 11 offline test suites. Live menu recognition is unverified. No independent security audit or Hypixel approval has been obtained. [Hypixel's rules](https://support.hypixel.net/hc/en-us/articles/6472550754962-Hypixel-Allowed-Modifications) say to assume modifications outside the permitted categories are disallowed.

Please report your versions, reproduction steps and expected versus actual behavior in Issues. Priorities include switching modes, restoring unlocks, partial claims and checking estimated versus realized profit.
