# Setup

## Fire TV discovery helper

Needs JDK 22 or later on the PATH (tested on 25), because the test runs straight from two source
files. There is nothing to build or install.

Run from the repository root, on the same network as the Fire TV:

```sh
java firetv/FireTvDiscovery.java
```

It prints one line per Fire TV: IP address, a tab, then the name. Options:

- `--timeout MS`: how long to listen for answers (default 3000).
- `--verbose`: print every response, and why it was matched or ignored, to stderr.

Exit codes: `0` found, `1` none found, `2` bad usage or network error.

Run the tests, which use a fake device and need no Fire TV:

```sh
java firetv/FireTvDiscoveryTest.java
```
