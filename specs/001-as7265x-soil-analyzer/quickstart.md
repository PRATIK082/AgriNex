# Quickstart

## 1. Protocol tests (no hardware)

```bash
cd protocol
python -m pip install -r requirements-dev.txt
python -m pytest tests -q
```

## 2. Simulator (phone/firmware development without the board)

```bash
python protocol/simulator/agrinex_sim.py --port 8000
# endpoints: http://127.0.0.1:8000/api/v1/device ...
```

Point the Android app's debug base URL at `http://10.0.2.2:8000/api/v1` (emulator)
or the host LAN IP (physical phone).

## 3. Firmware host tests

```bash
cd hardware/firmware/as7265x-soil-analyzer
cmake -S tests/host -B build/host && cmake --build build/host
ctest --test-dir build/host --output-on-failure
```

Building the ESP-IDF image requires ESP-IDF 5.x:

```bash
idf.py set-target esp32s3
idf.py build
idf.py -p COMx flash monitor
```

## 4. Analysis package

```bash
cd intelligence/soil-spectroscopy
python -m pip install -r requirements.txt
python -m pytest tests -q
python -m agrinex_soil.cli simulate --out build/simulated.csv
python -m agrinex_soil.cli train --input build/simulated.csv --target soc --out build/model
```

## 5. Android app

Open `platform/mobile/android/apps/soil-analyzer` in Android Studio (JDK 17,
Android SDK 35). Build variants: `debug` (simulator URL allowed), `release`
(device URL pinned, no cleartext outside SoftAP).

## Gate checks

| Gate | Command |
|---|---|
| G1 contracts | `python -m pytest protocol/tests -q` |
| G2 firmware logic | `ctest --test-dir hardware/firmware/as7265x-soil-analyzer/build/host` |
| G3 analysis | `python -m pytest intelligence/soil-spectroscopy/tests -q` |
| G4 app unit tests | `./gradlew :app:testDebugUnitTest` |
| G5 end-to-end | `python tools/e2e_sim.py` (simulator + contract assertions) |
