# Card layouts

In Lab, behind `lab.card-layouts`. Apart from the privacy page, the website says nothing of it until it leaves Lab: this is the text to put back then, by page and section.

## app/src/main/assets/skill/widgets-more.md

### What a card shows at each size

In place of:

````md
- `stat`: small shows `value`, `unit` and `label` only. Wide puts `delta` by the value and `more` between it and the label, as many as fit. `points` draw only on wide and large; large has `more` and the `progress` bar at the bottom, and a long `label` wraps over the room between, smaller to fit (in Plain, Tonal, Bold and Shape). `target` follows the value, or the label at 2x1.
````

this:

````md
- `stat`: small shows `value`, `unit` and `label` only. Wide puts `delta` by the value and `more` between it and the label, as many as fit. `points` draw only on wide and large; large has `more` and the `progress` bar at the bottom, and a long `label` wraps over the room between, smaller to fit (Split: two lines). `target` follows the value, or the label at 2x1.
````

In place of:

````md
- `image`: `caption` on large only. Cropped (`fit = "crop"`, the default), the picture covers a wide or large card.
````

this:

````md
- `image`: `caption` on large only. Cropped (`fit = "crop"`, the default), the picture covers a wide or large card. With `fit = "fit"` it is whole in every look.
````
