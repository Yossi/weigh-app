# Weigh
Android weight tracker that reads a Renpho scale over Bluetooth LE or from its red LED display with the camera, plus a self-hosted sync server.

## App
Open this folder in Android Studio and press Run. Sources are in `app/src/main`.

- `Reader.java`: reads the seven-segment digits (lb, one decimal, even last digit)
- `Ble.java`: Bluetooth weight from the scale (ES-CS20M, FCC ID 2A26P-ESCS20MA2); protocol from openScale
- `ScanActivity.java`: camera and weight entry screen
- `MainActivity.java`, `Chart.java`: history and chart
- `Db.java`, `Sync.java`: local storage and two-way sync
- `Reminder.java`: daily notification

## Server
Deploy `server/compose.yaml` as a Docker Compose stack. Edit the data path first.
The server code is embedded in that file; `server/server.py` is a readable copy, so change both together.
It listens on port 8765 with **no authentication**. Keep it on a private network such as a tailnet.
