The v9 files are reduced examples from the iOS 01c778d demo test fixtures,
with synthetic nested fields and rows for the remaining API models.
The demo server returned empty 403 responses to the two public GETs.

The v10 files are synthetic compatibility variants, not server captures.
They exercise the boolean edit_hide seen in parity testing, string IDs,
mixed flags and UTC offsets. The Rust plan at f0ca464b uses 9.14.2 as
its baseline. Both directories must produce equal Kotlin values.
