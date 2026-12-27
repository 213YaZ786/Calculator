<img src="fastlane/metadata/android/en-US/images/icon.png" width="96" alt="">

# Calculator

A calculator for Android. No account, no tracking, no ads.

<img src="fastlane/metadata/android/en-US/images/demo.webp" width="270" alt="Calculator filmed on a phone">

## What it does

- Exact results: 1÷3×3 is 1, √2×√2 is 2, sin 30° is 0.5. Digits are cut,
  never rounded, and unfold as far as you want.
- The result as you type, the exact form under it (2/3, 2√2, √2/2).
- Edit anywhere in the expression; percentages as people mean them
  (100+10% is 110).
- Scientific keys on a band that unfolds, all at once sideways and on
  tablets; degrees or radians, inverse functions.
- History by day, sealed on the phone: take back an expression or a
  result, still exact. Memory (M+, M−, MR).
- Converter: length, area, volume, mass, temperature, speed, time, data,
  pressure, energy, power, fuel economy, angle, and every currency, with
  the day's rates kept for use offline. Type an expression as the amount.
- Sheets: lines of words and numbers worked out as you type, names
  (rent = 800), labels (Food: 320.50), totals; sealed on the phone.
- "Calculate" on the text you select in any app: the result over it, to
  copy, to put in its place or to open in the calculator or a new sheet.
- A star keeps the units and currencies you use at the top of the list.
- Numbers written the way your language writes them: 12,34,567 in India,
  1.234.567 in Germany.
- A Quick Settings tile, icon shortcuts, a hardware keyboard.

## Install

Android 12 or newer. Install and update it with
[Store](https://github.com/213YaZ786/Store), or download the APK from
[Releases](https://github.com/213YaZ786/Calculator/releases).

## Check the file

Each release gives the file's SHA-512 and SHA-256 and the SHA-256 of the certificate that signed it.

- The file: `sha512sum Calculator-<version>.apk` must give the release's line.
- The certificate: `apksigner verify --print-certs Calculator-<version>.apk` must give `f006b86dadc9be1c68deab3f53500dc04f7cb03a69d5bbd79daa0cad8160431b`.
- Where it was built: `gh attestation verify Calculator-<version>.apk -R 213YaZ786/Calculator`.

## Privacy

What you calculate stays on your phone, sealed. The connections: the day's
exchange rates (jsDelivr, else pages.dev), only when you use a currency, and
the check for a new version on GitHub, made by Store when it is installed.

## Thanks

- Exact arithmetic: crcalc (Android Open Source Project, after Silicon
  Graphics' constructive reals) and ExactCalculator's UnifiedReal and
  BoundedRational (Android Open Source Project, LineageOS), Apache
  License 2.0.
- Computer algebra: Giac by Bernard Parisse (Université Grenoble Alpes),
  GPL-3.0, from GeoGebra's mirror, with GMP and MPFR (LGPL-3.0).
- Numerical methods: Hipparchus, Apache License 2.0.
- Exchange rates: exchange-api by Fawaz Ahmed, public domain.
- Units kept at the top of the converter: Unitto by Elshan Agaev, GPL-3.0.
- "Calculate" on the selected text: offline-translator by David Ventura,
  GPL-3.0.
- Characters dropped from a paste: Calculator by Pixelabs, MIT License.
- Digits grouped by language: ICU, Unicode License V3.
- Icons: Material Icons by Google, Apache License 2.0.

GPL-3.0 for the whole.
