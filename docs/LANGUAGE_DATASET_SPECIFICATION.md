# KUBERR KIRANA — Language Dataset Specification

Dataset format: UTF-8 JSONL or CSV with one record per utterance and stable `test_id`.

Required columns: `test_id`, `language_mix`, `spoken_sentence`, `expected_transcript`, `expected_item_name`, `expected_quantity`, `expected_unit`, `expected_value_paise`, `expected_intent`, `ambiguity_level`, `expected_response`, `actual_recognition`, `outcome`, `validation_status`, `speaker_id`, `recording_consent`, `environment`.

Coverage categories: local grocery vocabulary; quantity; weights/measures; money/value; product pronunciation; Hindi including Marwari-influenced speech; Vijayapura Kannada; English; mixed-language speech; add/change/increase/reduce/remove/restore commands; ambiguous speech; similar-sounding words; shop noise; fast speech; real-shop acceptance.

Use `NEEDS_LOCAL_VALIDATION` for expressions without local-speaker review. Collect recordings only with informed consent and retain only what participants agreed to. Keep actual recognition output separate from expected references. Do not fabricate recordings, outcomes, or accuracy. Urdu is excluded.

## Seed record

The product brief's phrase `Hindina item tegiri.` (remove previous item) may be included as a written test case only, with `validation_status=NEEDS_LOCAL_VALIDATION`, until Vijayapura speakers verify the phrase, transcript, intent and natural response. Ensure it is not conflated with `Mundina` (next) in command tests.

Initial written examples are in [`tests/language/dataset.csv`](../tests/language/dataset.csv). They are specification seeds, not recorded speech or evaluated ASR outcomes. `actual_recognition` and `outcome` remain blank until a real test is run.
