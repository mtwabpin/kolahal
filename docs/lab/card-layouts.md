# Card layouts

Waits for Card layouts to leave Lab. Then put this in the guide for AI assistants, which describes cards as everyone sees them.
The website has this feature already ([Card layouts](https://mtwabpin.github.io/kolahal/guides/widgets/#card-layouts)).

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
