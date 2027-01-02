# Building ArcPen

## Requirements
- Android Studio Hedgehog (2023.1) or later
- Android SDK 34

## Steps

1. Open the `arcpen-keyboard` folder in Android Studio.
   Android Studio will download Gradle and sync automatically.

2. Build → Generate Signed APK (or just run to a connected device / emulator).

3. Install the APK on your phone, then:
   - Open the **ArcPen** app
   - Tap **Step 1: Enable ArcPen** → turn on "ArcPen" in the keyboard list
   - Tap **Step 2: Select ArcPen** → choose it as your current keyboard

## How to type

Each character is a short circular gesture:

1. **Touch** the red centre disc
2. **Sweep** into one of the four quadrants (N / E / S / W)
3. **Arc** clockwise or counterclockwise through additional quadrants
4. **Return** to the centre disc — the character commits on release

Depth 1 = cross one quadrant boundary before returning (most common letters)
Depth 2 = cross two boundaries
Depth 3 = cross three boundaries
Depth 4 = full rotation, back to the starting quadrant

**Tap** centre → space
**Long-press** centre → backspace
**Corner buttons**: SHF | DEL (top) and 123 | ENT (bottom)

## Character map

```
          CCW │ CW
         ─────┼─────
North d1:  e  │  t
      d2:  d  │  c
      d3:  p  │  y
      d4:  q  │  x

East  d1:  n  │  s
      d2:  r  │  l
      d3:  g  │  v
      d4:  -  │  ?

South d1:  h  │  i
      d2:  w  │  m
      d3:  b  │  k
      d4:  z  │  j

West  d1:  a  │  o
      d2:  u  │  f
      d3:  ,  │  .
      d4:  '  │  !
```
