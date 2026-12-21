# KUBERR KIRANA — Test Strategy

## Release 1

- Pure domain unit tests for free-text item operations, quantity/unit edits, paise calculations, price-required behavior, discount bounds, payment/split payment, cancellation confirmation, undo/audit and duplicate event handling.
- Room DAO and migration tests for transactions, foreign keys, unfinished bill recovery and audit persistence.
- Receipt renderer tests for ordering, footer finality, wrapping, long bills, Kannada/Hindi/English text and 58/80 mm widths.
- Compose/UI tests for accessible manual entry, editing, price confirmation, checkout and persistent screen footer.
- Offline test with network disabled: launch, bill, payment, persisted recovery, report/receipt rendering. Bluetooth printer acceptance requires physical printers.

## Speech releases

Run curated Hindi, Vijayapura Kannada, English, Roman Kannada and mixed-language sets; measure WER/CER, quantity/unit, intent and unknown-item preservation. Test quiet/shop-noise, speakers, speed, interruptions, long utterances and language switching. Model quality/device claims require collected evidence.

## Release evidence

Record exact commands, environment, passed/failed/skipped counts and limitations. Never mark unexecuted tests passed. Build and test after meaningful milestones; current environment has no detected JDK, Gradle, Android SDK, or wrapper, so builds cannot yet be run here.
