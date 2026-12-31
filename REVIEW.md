# Review notes

## World list size (#166)

WorldListPageTest checks a 120 KiB budget for the layout tree JSON. It catches
growth in the module, but the rendered dialog includes glyphs and repeated hit
areas. Measure the outgoing dialog separately with a full page and descriptions.
The framework warns at 160 KiB and can switch to the plain dialog above 256 KiB.
Long descriptions can still reach that limit. Keep all lines and the plain
dialog's travel actions available.
