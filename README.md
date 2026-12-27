# CarPlay Quality of Life

A [NEMESIS](https://github.com/xwtk/hmg_nemesis) package for Hyundai/Kia Gen5W head units. It makes the car's own
buttons useful in CarPlay, and moves wireless CarPlay to another iPhone from the steering wheel.

| Button | With CarPlay up |
|---|---|
| MAP | CarPlay Maps instead of the car's navigation |
| Wheel phone button, short press | CarPlay Phone (in a call it still answers and hangs up) |
| Wheel phone button, held 3 s | Moves wireless CarPlay to another paired iPhone |
| Star | CarPlay Home |
| MEDIA | CarPlay Now Playing |
| Any button you pick | An app, such as Podcasts, Spotify or Waze (off until you pick one) |
| Voice, short press | Siri instead of the car's own assistant |
| Mute | Also pauses; un-mute (or volume up) goes on where it stopped |
| Track buttons | Can be swapped: next for previous, fast forward for rewind |

You can [choose other buttons](#choosing-buttons) for the four CarPlay screens and the app. Without CarPlay the short presses do what
they always did. Each feature can be turned off.

![The settings on the car's screen: which button opens what, with an On/Off switch for each feature](docs/settings.png)

The settings on the car's screen. The row above these, not shown, has the switch for automatic reconnecting and
**Reconnect now**.

## Tested on

One car: a 2024 Ioniq 5 (USA), software `NEEV23.USA.S5W_M.V016.010.260903`, NEMESIS 1.17.4, `projection.carplay-aa`
1.0.16, two iPhones. NEMESIS shows the package as compatible only there: the same model on other software gets a warning,
and other cars are marked incompatible. They may use other key codes, screen positions or framework calls. If you try it
on one anyway, reports are welcome.

**Use it at your own risk.** It runs a root service on your head unit. Try it parked first.

**AI-generated.** The code and documentation were written by Claude (Anthropic), directed and tested by GasDaddy.

## Install

1. For phone switching, install NEMESIS's Wireless CarPlay (`projection.carplay-aa`), pair both iPhones and use
   CarPlay on each once.
2. Install `carplay.qol-<version>.zip` with NEMESIS, or from a shell:
   `nemesis root -c 'nemesis install /path/to/carplay.qol-1.3.0.zip'`

To remove it, uninstall it in NEMESIS Manager. It changes no system files, and its settings and logs are deleted a minute
later (leave the car on until then).

**Other button packages:** [gen5w-button-mapper](https://github.com/DeFlight/gen5w-button-mapper) and similar packages can act
on the same buttons. The two haven't been tested together. If you use one, turn off the overlapping buttons here or
there.

## Switching phones

Hold the wheel's phone button. After 3 seconds it switches, while you're still holding; letting go sooner does nothing.
The settings screen changes how long. It doesn't switch during a call.

The app first looks for the next phone over Bluetooth, for up to 14 seconds, and CarPlay keeps running meanwhile. If the
phone isn't nearby or its connection doesn't hold, CarPlay stays where it is. Then the switch itself took 3 to 17 seconds
in the car. If CarPlay isn't up on the new phone after 35 seconds, or 15 without Bluetooth, it goes back to the first
phone. Afterwards the CarPlay screen is opened if the car doesn't do it. (Those times are from 1.2.0; in 1.3.0 only a switch to
a phone that wasn't there has been tried in the car.)

Both phones need Bluetooth and Wi-Fi on. The car's Wi-Fi settings screen stops its hotspot, and CarPlay with it, so keep
it closed.

With three or more iPhones paired, each hold moves to the next one. A phone that couldn't be reached is passed over for
5 minutes, unless the others couldn't be reached either. This hasn't been tried in a car with more than two.

The car still gets the long press too, and may do its own thing with it.

If CarPlay isn't up at all and an iPhone is on the car's Bluetooth, the hold reconnects that phone instead. If that
doesn't work, the next hold tries the other one.

## If CarPlay won't connect

If an iPhone is linked with the car but wireless CarPlay isn't up, the package reconnects it by itself, once:

- after about 20 seconds, or 10 without the car's hotspot;
- after the car was on Wi-Fi, as soon as its hotspot is back. The car gives up on CarPlay while it's on Wi-Fi and doesn't
  try again by itself.

It doesn't do that in a call, while the car is on Wi-Fi or its Wi-Fi screen is open, or after CarPlay was ended. Turn it
off with **Force wireless CarPlay reconnect** in CarPlay Buttons, or `auto_reconnect=0`.

To do it yourself, tap **Reconnect now** in CarPlay Buttons, or hold the wheel's phone button. It clears what can keep
CarPlay from starting and is otherwise only cleared by a restart: the car still remembering another CarPlay phone, NEMESIS
waiting for its CarPlay button after an earlier session was ended, and a Bluetooth link with no CarPlay on it. If CarPlay
isn't up after 35 seconds it says so.

Tested after the car was on Wi-Fi. Now and then CarPlay also fails to come up when the car is started; the cause isn't
known yet, and whether this helps then hasn't been seen.

CarPlay runs over the car's own hotspot, and opening the car's Wi-Fi screen turns that off. If it's off, Reconnect turns it
on first. The car can't have a hotspot while it's on a Wi-Fi network itself, so turn the car's Wi-Fi off before you try.

It also saves the head unit's log of the attempt. If CarPlay still doesn't start, tap **Save report** before you restart.

## Choosing buttons

Open **CarPlay Buttons** from the car's apps or NEMESIS Manager, tap **Change** next to one of the four
CarPlay screens or Fav App, and press the button you want. **On** / **Off** beside it turns that one off and back on. If
that button already opened something else here, the two trade places.

- Volume, mute, power, back and home can't be picked. The wheel's phone button can only open CarPlay Phone.
- A button you pick stops doing its own job while CarPlay is up, except in a call. A button you no longer use is stock again.
- For buttons the car gives apps no say in (MODE, voice, track and others), and for swapped track buttons, the package
  switches on an Android accessibility service that sees button presses before the car does. Siri on the voice button needs it,
  so it's on unless you turn that off. It only looks at buttons, and other accessibility services are left alone.

CarPlay Home is a touch on CarPlay's Home icon. If another screen is in front, the package brings CarPlay up first and
waits `home_wait_ms` before touching. Holding the button for over a second is left to the car.

If it touches the wrong spot, start CarPlay, tap **Teach** in CarPlay Buttons and touch the Home button (the square in
the bottom left) once. The spot is saved and tried right away.

## A button for an app

Next to **Fav App**, tap **Pick app** and choose one, then give it a button with **Change**. The app has to be a CarPlay
app and be on the iPhone. For one that isn't in the list, put its link (`app=example:`) in settings.conf.

The iPhone doesn't say whether it opened anything. Podcasts, Apple Music, Spotify, Google Maps, WhatsApp and Home Assistant
work in a 2024 Ioniq 5; **the other apps have not been tried in a car yet.** Libby isn't in the list: the link tried for it
did nothing.

## Siri on the voice button

The car starts Siri when you hold the voice button, and its own assistant on a short press. With this package a
short press is Siri too:

- While a CarPlay session runs, the voice button is Siri however long you press it. The car's own assistant isn't on the
  button then. Without CarPlay nothing changes.
- With Siri or the car's assistant already on, and in a call, the press is left to the car.
- To get the car's assistant back, turn **Disable car's voice assistant** off in CarPlay Buttons. Giving the voice
  button to something else there turns Siri off too. Updating from before 1.3.0 turns this on, unless you already gave the
  voice button another job here.

The package has the car make the long press itself, so there's no need to hold.

## Settings

Everyday settings are in CarPlay Buttons on the car's screen. All of them are in
`/data/nemesis/carplay-qol/settings.conf` on the head unit; [the defaults](package/defaults/settings.conf) explain each
line. Updates keep your copy; 1.1.0 renames `star_button`, `star_x` and
`star_y` in it, and raises `hold_ms` to 3000 if it was still the old default of 800. With more than two iPhones,
`phones=Ann,Bob` picks which ones take turns, and in what order.

## How switching works

Connecting the next phone's Bluetooth isn't enough. The app and its service also:

1. **Clear the old "CarPlay phone" address.** It outlives its session, and the Bluetooth service refuses the new phone's
   CarPlay link while it's set.
2. **Open the CarPlay link** (iAP2 over SPP) if the phone doesn't, and reopen one that came up too early or that no
   CarPlay session starts on.
3. **Keep the old phone out for up to 50 s.** It's still on the car's hotspot and would take the session straight back,
   so its traffic is dropped by Wi-Fi address (`iptables`/`ip6tables`, `mangle` table). This only happens on the car's own
   hotspot (192.168.0.x), and a restart clears it.
4. **Send the old phone away if it reconnects first.** Otherwise the car waits up to 40 s for a CarPlay session that can't
   start.

## If something doesn't work

- Tap **Save report** in CarPlay Buttons, with a USB stick in the car. It writes `carplay-qol-report.txt`: your settings,
  this package's logs, and the few lines of the head unit's log about CarPlay's connection. Phone names and Bluetooth and
  Wi-Fi addresses are replaced (Phone1, address1). Look through it, then attach it to an issue here. Without a stick it's
  only saved as `/sdcard/carplay-qol/carplay-qol-report.txt`.
- Buttons and switching: `/sdcard/carplay-qol/log.txt`. Service: `/data/nemesis/carplay-qol/service.log`.
- `debug=1` also saves the head unit's log for each switch in `/data/nemesis/carplay-qol/`.
- The home button touches the wrong place: tap **Teach**, or change `home_x` and `home_y`. If it only fails when CarPlay wasn't on screen,
  raise `home_wait_ms`. The log has a line for every press.
- Holding does nothing: find your button's code with `getevent` and set `switch_key`.

Except for the report, these logs contain phone names and parts of Bluetooth and Wi-Fi addresses; debug logs contain more.
Post the report instead.

## Build

Needs Docker and Python 3. `./build.sh` runs the tests, builds the app, signs it and writes `dist/carplay.qol-<version>.zip`.
The first run makes a signing key in `keys/`: back it up, and don't commit it.

`app/stubs/` holds empty stand-ins for the car's own classes, for compiling only. No Hyundai or Kia code is included.

## License

MIT: see [LICENSE](LICENSE).
