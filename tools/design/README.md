# Design tools

Two pages for trying out the launcher's look in a browser. Both read the launcher's own colors, icons, sizes and font, and neither changes the launcher.

| Folder | Page | What it is for |
| --- | --- | --- |
| `ribbon-tuner/` | `ribbon-tuner.html` | Sliders for the light ribbon behind the consoles and the game cards. Export gives the values by launcher file. |
| `design-system/` | `one-light.html` | Mockup of every screen in the "one light" design, with its own tuner. |

Build a page with `node tools/design/<folder>/build.mjs`, then open the file it writes.

The pictures are not in the repo, because they are game art, movie stills and TV screenshots. A fresh copy of the repo needs `.jpg` files in `ribbon-tuner/src/art/`, `design-system/src/art/` and `design-system/src/now/` before it can build. Each file's name is the title shown in the page.
