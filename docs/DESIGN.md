# Design

How Healthbase looks and behaves on the Mac, the iPad, the phone and the watch. It is the standard for every change, also for
small ones: a screen that works but does not meet this page is not finished.

**The bar:** Healthbase should feel as if Apple's own health team made it. Calm, exact and quick, with nothing on screen that does
not earn its place. When this page has no answer, follow Apple's
[Human Interface Guidelines](https://developer.apple.com/design/human-interface-guidelines/). Learn from how Apple does it; never
copy its icons, artwork or names.

## Principles
1. **Content first.** The person's number or next step is the strongest thing on the page. Frames, lines and labels step back.
2. **One thing leads.** Each page has one headline and each card one message. If two things compete, one becomes smaller or moves a tap away.
3. **Take away before adding.** First remove, merge or shorten. Space separates better than another line or box.
4. **Colour means something.** Each subject has one colour, used for its data and its main action. Everything else is black, white and grey.
5. **It answers at once.** Every tap shows a response straight away. Movement explains where something came from, never decorates.
6. **It forgives.** Undo instead of "Are you sure?". Ask first only when something cannot be brought back.
7. **Everybody can use it.** Readable contrast, large targets, larger text, reduced motion, keyboard and screen reader are part of finished.
8. **The same everywhere.** One name, colour, icon and order on every device, in the form that is natural there.

## Type
The system font only: SF on Apple devices, the phone's own sans on Android. Sizes in px on the Mac and sp on the phone.

| Use | Size | Weight |
| --- | --- | --- |
| Page title | 28 to 34 | Bold (medium on Android) |
| Lead number | 44 to 84 | Semibold (medium on Android) |
| Number in a tile | 28 to 34 | Semibold (medium on Android) |
| Goal or card headline | 20 to 28 | Semibold or bold |
| Body | 15 to 17, phone 14 to 16 | Regular |
| Card label | 13 | Semibold, second grey |
| Note | 12 to 13 | Regular |

* Sentence case. No labels in capitals and no letters spread apart.
* No thin or light weights: they fade on a dark screen.
* Digits that change or stand in columns are tabular, so they do not jump. Units are smaller and grey.
* Nothing new below 12, except the names in the tab bar and on chart axes (11).

## Colour and surfaces
| Role | Phone (`Ui`) | Mac (CSS) |
| --- | --- | --- |
| Background, near black | `BG` | `--bg` |
| Card | `surface()` | `.card` |
| Text | `TEXT` | `--ink` |
| Second text | `TEXT_2` | `--ink2` |
| Quiet text | `TEXT_3` | `--muted` |

* Text has a contrast of at least 4.5 to 1 on the surface it stands on, the quiet grey included.
* Subject colours come from the palette. Do not invent a colour for one card, and never let colour alone carry the meaning: add a word, shape or sign.
* Glass is for what floats above the page: tab bar, sheets, snackbars and round buttons. Cards are quiet and solid, never glass on glass.
* No neon glow, and no gradient that is there for effect. Only the goal card carries a faint tint. Depth comes from a slightly lighter surface and a hairline edge.

## Layout
* Distances in steps of 4: 4, 8, 12, 16, 20, 24, 32. Cards have 20 to 22 inside and 12 to 16 between them.
* Corners: cards 26, sheets 28 to 30, fields and rows 12 to 14, buttons and chips fully round on the phone. A shape inside another has the smaller radius.
* Text lines stay under about 70 characters. Align to the same left edge within a card.
* Check phone (up to 599), tablet (600 to 899) and desktop (from 900). Nothing is cut off, overlaps or hides behind the floating buttons.

## Controls
* **One filled button per card**, for what most people will do. Others are tinted (a faint fill of their colour) or plain text. No outlined buttons.
* In a group of choices only the chosen one has colour; the rest are grey.
* Targets are at least 44 by 44 on Apple devices and 48 by 48 dp on Android, also when the drawing is smaller.
* Use the control people know: switch, segmented control, wheel, sheet, search field.
* Every control has its states: normal, pressed, hovered and keyboard focus (on the Mac), chosen, off and busy.
* Icons come from one family with one line weight, and have a spoken name when they stand alone.

## Movement
* 150 to 350 ms, quick at the start and soft at the end, without bouncing for show. What opens from below closes to below.
* The page never jumps: keep the scroll position, and change numbers in place.
* With "reduce motion" on, things appear without travelling.

## Words
* Say what it is and what to do, in the words of a friend who knows the subject. Short sentences, no jargon, no exclamation marks.
* Buttons are verbs: "Log a meal", not "OK".
* An empty page says what will appear there and how to get it. An error says what happened and what to do next, without blame.

## Charts
* The answer in words first, the chart below it. Few grid lines, few labels, the current day strongest.
* Touch or hover gives the exact value and time. A missing value is a gap, never a zero.

## Before it is finished
Look at the real screen, not only at the code, and answer these with yes:

- [ ] Is it clear within two seconds what matters most and what to do?
- [ ] Was everything removed that could be?
- [ ] Do type, colours, distances and corners come from this page and the shared helpers?
- [ ] Does it hold with no data, one day of data, long words and large text?
- [ ] Is every target big enough, every text readable, and does it work by keyboard and with reduced motion?
- [ ] Is it the same on the Mac and the phone, in all three widths?
- [ ] Would it look at home beside Apple's own Health and Fitness apps?

New shared styles go into `Ui.java` (phone), `Look.java` (watch) and the style sheets of the Mac app, never into one page.
Older screens that miss a point are brought up to this standard when they are next changed.
