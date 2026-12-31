# The drawings of the lock screen

Each one is a model of physics computed once on the PC, 1650 by 2200, in the 16 grays that the panel really has: values
`16k+4`, and 255 for white. The app keeps them in `packages/apps/BooxHome/res/drawable-nodpi/lock_*.png`, with 4 bits a dot.

    gcc -O3 -march=native -ffast-math -o nat nat.c -lm; gcc -O3 -march=native -ffast-math -o nat2 nat2.c -lm
    python campo.py                                  # seta, sedici
    python due.py gruppo|agata|rami|mappa
    python tre.py rondini|farfalla|velo|brina|spirali|quasi|onde|corallo

They need numpy and Pillow, and take about a minute each. To add one: save it with `save()` of `com.py`, copy it among the
resources, add a line to `Drawings.java` and its two names to the strings.
