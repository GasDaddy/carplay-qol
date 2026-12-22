# CarPlay Quality of Life

A [NEMESIS](https://github.com/xwtk/hmg_nemesis) package for Hyundai/Kia Gen5W head units. It makes the car's own
buttons useful in CarPlay, and moves wireless CarPlay between two iPhones from the steering wheel.

| Button | With CarPlay up |
|---|---|
| MAP | CarPlay Maps instead of the car's navigation |
| Wheel phone button, short press | CarPlay Phone (in a call it still answers and hangs up) |
| Wheel phone button, held about 1 s | Moves wireless CarPlay to the other paired iPhone |
| Star | CarPlay Home |
| MEDIA | CarPlay Now Playing |
| Mute | Also pauses; un-mute plays again |

Without CarPlay the short presses do what they always did. Each feature can be turned off.

## Tested on

One car: a 2024 Ioniq 5 (USA), software `NEEV23.USA.S5W_M.V016.010.260903`, NEMESIS 1.17.4, `projection.carplay-aa`
1.0.16, two iPhones. NEMESIS shows the package as compatible only there: the same model on other software gets a warning,
and other cars are marked incompatible. They may use other key codes, screen positions or framework calls. If you try it
on one anyway, reports are welcome.

**Use it at your own risk.** It runs a root service on your head unit. Try it parked first.

**AI-generated.** The code and documentation were written by Claude (Anthropic), directed and tested by GasDaddy.

## Install

1. Remove `ioniq.cpkeys` and `ioniq.cpswitch` if you have them: this package replaces both.
2. For phone switching, install NEMESIS's Wireless CarPlay (`projection.carplay-aa`), pair both iPhones and use
   CarPlay on each once.
3. Install `carplay.qol-<version>.zip` with NEMESIS, or from a shell:
   `nemesis root -c 'nemesis install /path/to/carplay.qol-1.0.0.zip'`

To remove it, uninstall it in NEMESIS Manager. It changes no system files, and its settings and logs are deleted a minute
later (leave the car on until then).

**Other button packages:** [gen5w-button-mapper](https://github.com/DeFlight/gen5w-button-mapper) and similar packages can act
on the same buttons. The two haven't been tested together. If you use one, turn off the overlapping buttons here, in
`settings.conf`, or there.

## Switching phones

Hold the wheel's phone button for about a second and let go. If the other phone's CarPlay
isn't up after 45 seconds, it goes back to the first phone. Both phones need Bluetooth and Wi-Fi on. The car's Wi-Fi
settings screen stops its hotspot, and CarPlay with it, so keep it closed.

The car still gets the long press too, and may do its own thing with it.

## Settings

`/data/nemesis/carplay-qol/settings.conf` on the head unit; [the defaults](package/defaults/settings.conf) explain each
line. Updates keep your copy. With more than two iPhones, `phones=Ann,Bob` picks which ones take turns, and in what order.

## How switching works

Connecting the other phone's Bluetooth isn't enough. The app and its service also:

1. **Clear the old "CarPlay phone" address.** It outlives its session, and the Bluetooth service refuses the new phone's
   CarPlay link while it's set.
2. **Open the CarPlay link** (iAP2 over SPP) if the phone doesn't, and reopen one that came up too early.
3. **Keep the old phone out for up to 50 s.** It's still on the car's hotspot and would take the session straight back,
   so its traffic is dropped by Wi-Fi address (`iptables`/`ip6tables`, `mangle` table). This only happens on the car's own
   hotspot (192.168.0.x), and a restart clears it.

## If something doesn't work

- Buttons and switching: `/sdcard/carplay-qol/log.txt`. Service: `/data/nemesis/carplay-qol/service.log`.
- `debug=1` also saves the head unit's log for each switch in `/data/nemesis/carplay-qol/`.
- Star touches the wrong place: change `star_x` and `star_y`.
- Holding does nothing: find your button's code with `getevent` and set `switch_key`.

These logs contain phone names and parts of Bluetooth and Wi-Fi addresses; debug logs contain more. Look through them
before posting one.

## Build

Needs Docker and Python 3. `./build.sh` runs the tests, builds the app, signs it and writes `dist/carplay.qol-<version>.zip`.
The first run makes a signing key in `keys/`: back it up, and don't commit it.

`app/stubs/` holds empty stand-ins for the car's own classes, for compiling only. No Hyundai or Kia code is included.

## License

MIT: see [LICENSE](LICENSE).
