# Storage ESP (Fabric, Minecraft Java 1.21.11)

Client-side mod. Outlines + fills chests, trapped chests, ender chests, barrels,
shulker boxes (and optionally hoppers, furnaces, droppers/dispensers, brewing
stands) through walls. Double chests are merged into one box.

- Right Shift -> open the menu (rebind in Controls > Storage ESP)
- Toggle key  -> unbound by default, set it in Controls
- Settings save to config/storageesp.json

Uses Mojang mappings and Fabric's 1.21.11 custom render pipeline API.

## Build with GitHub (no setup)
1. Create a NEW repo and upload everything in this folder (the .github folder too,
   or add .github/workflows/build.yml by hand with "Create new file").
2. Actions tab -> wait ~3 min -> open the run -> download "storageesp-1.21.11-jar".
3. Put the jar in .minecraft/mods with Fabric Loader + Fabric API for 1.21.11.
