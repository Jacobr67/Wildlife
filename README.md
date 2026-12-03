# Wildlife 2.0.0

Real animals live around you: **red foxes, roe deer, mountain hares, hooded crows, reindeer, pigs, cows, moose and bats**
on land and in the air, and **reef fish, reef sharks and manta rays** in the sea.

- Detailed, fully animated models (CC0, colour textures up to 2048 px, three levels of detail each).
- Animations follow what each animal does: grazing, rooting and pecking, walking, trotting and hopping, flying,
  swimming, gliding. The walk and run cycles speed up and slow down with the animal.
- Every animal is a little different: its own size (88-112 %), a slight shade and its own voice pitch.
- Quiet, natural sounds (barks, caws, grunts, moos, a hare's thump, bat chirps) that fade with distance and follow your
  view. Fish, sharks and rays are silent.
- Fish, sharks and manta rays only appear in water deep enough for them and always stay below the surface.
  Crows fly by day and land now and then; bats fly at night; cows are out by day.
- Shy animals run, fly or swim off when you come close.
- At most 48 animals at once (setting `maxAnimals`). Nothing is saved: animals appear out of sight and are removed again
  when far away. Peaceful and singleplayer only.
- The animals are lit, shaded and fogged by the game's own lighting.

## Requirements

- EdenMods with **Eden Mod Loader 0.9.6 or newer** (loader API 5, the G-buffer hook added in 0.9.5). Older loaders skip this mod.
- Two builds: `Wildlife (1.11)` for the regular game build and `Wildlife (1.11d beta)` for the Steam beta build.

## Install

This repository is the source for Wildlife 2.0.0 (public 1.11 and Steam 1.11d beta). Built release zips can be added on GitHub later.

1. Close the game.
2. After building (see `build.sh`), copy the public `wildlife` folder into `C:\EdenMods\mods\` for the regular 1.11 game.
3. Copy the beta `wildlife` folder into `C:\EdenMods [BETA]\mods\` for the Steam 1.11d beta.
4. Start the game with EdenModLoader **0.9.6 or newer** and press F8 to confirm Wildlife is listed and on.

It replaces Wildlife 1.x: the old stylized animals are gone; any left in a running world are removed.

## Build

You need JDK 17+, local copies of both game jars (not included, do not add them to this repository), `EdenModLoader.jar` 0.9.6+, and (to rebuild models from the tevy.dev glTF sources) Node.js with the packages in `tools/package.json`. `build-assets/` already holds the converted models, textures and animations, so a code-only rebuild does not need Node. See `build.sh`. Public source is in `src/`; the 1.11d beta source (one renamed chat method) is in `beta/src/`, also produced by `build.sh`.

## Chat commands

- `/wildlife` status: animals around you, species loaded, draw time
- `/wildlife list` species names
- `/wildlife spawn <name>` a group in front of you (water animals: in the nearest deep water). Names: fox, deer, hare,
  crow, reindeer, pig, cow, moose, bat, fish, shark, manta
- `/wildlife clear` removes all animals (new ones appear over time)
- `/wildlife reload` reads `wildlife.properties` again

## Settings (`wildlife.properties`)

`maxAnimals`, `soundVolume` (0.25), `sounds`, `callInterval`, `shyness`, spawn and remove distances, `drawDistance`,
`detailDistance1` / `detailDistance2` (level of detail), `textureSize` (2048, or 1024 / 512 for less video memory), and
per species `<name>`, `<name>Groups`, `<name>SizeMin`, `<name>SizeMax`.

## Limits

- The animals do not cast shadows.
- Animals walk on the ground height the game reports; on unusual block structures they may clip a little.
- Using all twelve species at full texture size needs roughly 300 MB of video memory; lower `textureSize` if needed.

## Credits

3D animals: tevy (https://tevy.dev), CC0 1.0. Two sounds from CC0 recordings on Wikimedia Commons; the rest synthesized.
Details in `CREDITS-LICENSE.txt`.

Unofficial community mod for Eden Crafters. Not affiliated with, endorsed by or supported by Osaris Games.
