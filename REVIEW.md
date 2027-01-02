# Review notes

## World list size (#166)

WorldListPageTest checks a 120 KiB budget for the layout tree JSON. It catches
growth in the module, but the rendered dialog includes glyphs and repeated hit
areas. Measure the outgoing dialog separately with a full page and descriptions.
The framework warns at 160 KiB and can switch to the plain dialog above 256 KiB.
Long descriptions can still reach that limit. Keep all lines and the plain
dialog's travel actions available.

## World protection limits (#173)

A flaming arrow can detonate a TNT minecart before the vehicle damage event fires. The explosion can hurt nearby mobs. Players can also place and break cushions (`Cushion`) in protected worlds.
Cushion removal uses a separate break event. Revisit these cases if protection expands to detonation or cushion events.

## Secondary use on interactive blocks (#177)

With interaction protection enabled, secondary use may direct water beside a fence.
Sneaking also selects adjacent placement and cannot force waterlogging.
A chest or cauldron can consume the client click before it sends the bucket or boat use,
leaving no use event to report. Sneaking skips block use so the client can try the item
where placement is valid. Keep native targeting and item checks. Revisit if the server
can skip block use independently of item targeting.
