# Graphical Remote Mode — 0.5.6 preview

- Separate application ID com.mixtervee.irstudio.v056preview. Existing workshop and v0.5.4/v0.5.5 installs untouched.
- Built-in Android ConsumerIrManager only, one selected saved Pronto waveform per tap. No USB transmission, automatic repeats, vendor cloud, firmware modifications, or new permissions.
- Offline WebView based on Graphite Dark/Pearl Light prototype; theme persisted. Only bundled HTML loads; bridge accepts saved-item index and uses native decoder. Original twelve-column grouping, spaces and labels retained. When all five navigation commands have unique matching labels, smart controls group them, plus optional volume/channel rockers; other commands remain accessible and original layout is selectable. Smart matching is heuristic; no invented commands.
- Remote Mode uses currently selected workshop remote, then Workshop closes it. Import or restore a backup into preview. Do not uninstall earlier versions.
- Unlearned buttons disabled in Remote Mode; use Workshop to learn.
- Later: separate device-validated USB transport, richer themes, numeric keypad, visual editor, favorites and orientation.
- Test first using Xflyee 099 Color Switch and Brightness Up, with the USB dongle disconnected. Confirm once-only response, themes, Workshop return and no layout/data changes. Then test imported TV navigation.
- CI is configured to require reusable signing secrets. No device testing claimed.
