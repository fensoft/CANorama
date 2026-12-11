# ESP test fixtures

`cdc-plugin.json` is a stable scenario reserved for generic-engine tests:
chunked JSON transfer, storage, RX conditions, six TX emissions, journal,
suspension and restart. It is read directly as strict JSON, without Android
tools or comment processing.

This file does not configure the product and is not synchronized to devices.
Android remains the source of truth for production plugins. The fixture is
intentionally independent of Android assets and must not automatically track
their changes.
