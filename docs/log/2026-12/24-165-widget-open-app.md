**2026-12-24 — opening the app onto widget-started playback (#165, PR #218).** It showed no player
and seeked the audio back. The app now adopts a service that already holds a queue and restores only
an empty one; a paused restore no longer reads 0:00; a widget tap opens Now Playing once, closing the
queue sheet or select mode first. Device repro and design: [[widget-open-app-plan]],
[[widget-open-app-design]]. Unit 683, instrumented 320 on the tablet. #165 stays open.

<!-- order: 11 -->
