# KUBERR KIRANA

Offline-first Android billing assistant for Indian kirana shops.

The application is being built in phased releases. The source includes manual free-text billing, Room-backed bill snapshots, paise checkout rules, receipt/PDF sharing, Bluetooth printing, offline Hindi Vosk voice billing by default, and an experimental opt-in Kannada IndicConformer CTC path. The current Kannada model is checksum-pinned and included by the GitHub Actions APK build. This M4 implementation still needs CI results and physical-device acceptance; English and natural Kannada-Hindi-English mixed-language acoustic recognition are not implemented or claimed. Khata, expenses, reports, backup and licensing remain unimplemented.

The app does not require product registration and does not manage inventory. Bill item names are free text, and prices must be entered and confirmed by the seller.

Developer: www.svanamsofts.com

Vijayapur

6360953674

Project audit, architecture, roadmap, requirements, and progress are documented under [`docs/`](docs/).
