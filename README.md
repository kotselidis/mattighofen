# Mattighofen since 1721

A journey through the time of an Austrian town. It begins in an engraving from 1721. The engraving gets depth and stands in the real valley. Then the town rises from the first exact map, made between 1824 and 1830, and today's town grows out of that. Java draws all of it on your GPU with [TornadoVM](https://github.com/beehive-lab/TornadoVM).

![The town rises from the map of the 1820s, with the history of the castle](media/house.jpg)

| | |
|---|---|
| ![The engraving of 1721](media/1721.jpg) | ![The engraving in the real valley](media/valley.jpg) |

![Mattighofen today](media/today.jpg)

It has three real moments: 1721, the 1820s and today. What happened between them is not shown as it was.

## Run it

You need a Mac with Apple silicon and JDK 25.

```bash
git clone https://github.com/kotselidis/mattighofen
cd mattighofen
./run.sh
```

Then open http://localhost:8210. Drag to turn, scroll to come closer, hold Shift and drag to move. Click any house to read its address, its height and whether the old map already has a house there. The red points are nine buildings with a longer history.

## The narrator

A calm voice tells the journey and the history of the nine buildings. You can turn it off. It is synthetic: [Kokoro](https://huggingface.co/hexgrad/Kokoro-82M), an open speech network, made in Java with [jinfer](https://github.com/qxoticai/qxotic). The recordings are part of the demo, so nothing has to be downloaded. To change what she says, edit `lines.json` in `src/main/resources/META-INF/resources/voice` and run `tools/speak.py` and `tools/Voice.java`.

## What is real

| | |
|---|---|
| **Drawn in 1721** | The engraving by Michael Wening, put into the valley from the place that fits eight places in his picture and on the map of the 1820s, such as the four corners of the pond: on the meadows about 600 m south-west of the church. A ninth place, the north end of the square, does not fit. The compass that he drew points about 25 degrees away from this result. He drew the houses about twice as high as they can have been, so they are pressed together. How high he stood is an estimate. |
| **Mapped 1824–1830** | The Urmappe, the first exact map, made for a tax on land. Red houses are stone, yellow ones wood. A program finds them by their color and misses some small and pale ones. The map can be some meters off. |
| **Measured** | The ground, the houses and the trees, by laser from a plane, one height for each square meter. The colors are an aerial photo. The church, the castle and the ground have the shape of today, also in 1721. |
| **A guess** | How high the houses of the 1820s were. The order in which today's houses appear: first the 120 that stand where the old map has a house (they can be newer houses in the same place), then the others from the town square outwards. |

## Data

`tools/prepare.py` makes the files in `src/main/resources/data` from:

- Heights and aerial photo: [BEV](https://www.bev.gv.at), [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/), cut out and changed
- Map of the 1820s: Land Oberösterreich, [data.ooe.gv.at](https://data.ooe.gv.at), [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/), cut out and changed
- Outlines of the houses: © [OpenStreetMap contributors](https://www.openstreetmap.org/copyright), ODbL
- History of the nine buildings: written from [German Wikipedia](https://de.wikipedia.org/wiki/Liste_der_denkmalgesch%C3%BCtzten_Objekte_in_Mattighofen) articles by its authors, [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/). Our texts in `stories.json`, and what the narrator says about these buildings, are under the same license.
- Engraving: [Michael Wening](https://commons.wikimedia.org/wiki/File:Wening_B038b_Mattighofen,_Markt.jpg), 1721, public domain

## License

The code is under the [Apache License 2.0](LICENSE). The data keeps the licenses of its sources, as listed above; the outlines of the houses in `houses.json` and `houses.png` are under the [ODbL](https://opendatacommons.org/licenses/odbl/1-0/). The pictures in `media` show this data, so its credits apply to them too.
