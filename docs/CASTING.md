# Casting

## Routes

The TV usually downloads the stream itself. This is the direct route. It uses no battery on the phone, but it fails in these cases:

- The stream needs a `User-Agent`, `Referer` or `Origin` header. The default receiver cannot send them.
- The stream server does not send CORS headers. The receiver is a web page, and it rejects such streams.

In those cases the phone downloads the stream and passes it to the TV. This is the relay route.

`CastRouter` chooses the route:

| Situation | Route |
| --- | --- |
| The channel needs HTTP headers | Relay |
| "Always cast through this phone" is on | Relay |
| This stream needed the relay before | Relay |
| Anything else | Direct |

If the TV reports that a direct stream failed to load, or nothing plays within 25 seconds, the app tries once more through the relay. When that works, the stream is remembered. If the relay fails as well, the player shows the reason and a retry button.

The app listens to the receiver through `RemoteMediaClient.Callback`. Media3 does not report receiver load errors through `Player.getPlayerError()`.

## Relay

`RelayServer` is a small HTTP/1.1 server. It runs only while a relayed channel is playing.

- HLS playlists and DASH manifests are rewritten so that every address inside them points back to the phone.
- Segments are copied without conversion. Nothing is transcoded, so the TV must support the format.
- Range requests, `HEAD`, CORS and preflight requests are supported.
- A wake lock and a Wi-Fi lock keep the phone awake during a relay. The wake lock ends after six hours.

### Security

- The server listens only on the address of the local network, on a random port.
- Every channel gets a new random 128-bit token. A request without it gets status 403.
- Only folders that the original stream referred to can be requested. The relay is not an open proxy.
- A public stream cannot make the phone fetch private addresses. Private addresses work only when the channel itself is on the local network.
- Traffic between the phone and the TV is plain HTTP. Receivers reject certificates they do not know, so HTTPS is not possible without a public host name.

### Permission

Android 17 protects the local network. The app asks for the permission the first time a channel needs the relay, or when a channel itself is on the local network. Direct casting works without it. After a refusal the player has an **Allow access** button. It asks again, or opens the system settings when Android no longer shows the question.

## Messages

| Message | Meaning |
| --- | --- |
| Allow access to the local network | The permission is missing |
| Connect the phone to the same Wi-Fi network | The phone has no address on a local network |
| The TV cannot reach this phone | The relay got no request. Common causes are guest networks, client isolation and a VPN |
| The TV cannot play this channel | The stream is offline, blocked in the country or in a format the TV does not support |

## Test on a real TV

Automated tests cover the relay and the route decisions. They cannot replace a receiver. Before relying on a change to casting, check these by hand:

1. Cast a channel that works directly. The log shows `direct route`, then `playing`.
2. Turn on "Always cast through this phone" and cast the same channel. The log shows `relay route` and relay requests.
3. Turn the setting off and cast a channel that needs headers. It uses the relay without asking.
4. Lock the phone for ten minutes during a relay. The picture does not stop.
5. Press next and previous in the app and in the notification.
6. Change the volume in the player.
7. Close the app during direct casting, open it again and check that the mini player appears.
8. Turn off Wi-Fi during a relay. The app shows a message and does not crash.
9. On Android 17, refuse the permission, read the message, then allow it and try again.
