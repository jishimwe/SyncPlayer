**2026-12-27 — one shared script drives the tablet (#247).** `scripts/device/drive.py` takes a list of steps (`fresh`,
`tap`, `scroll-to`, `shot` and so on), so a tablet job needs no tapping code of its own. It runs only inside
`device-test.sh run`, and a failed step saves the picture and the texts. #247 stays open until three tablet jobs in a
row have needed nothing else.

<!-- order: 33 -->
