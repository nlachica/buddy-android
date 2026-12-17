# Verification: 039-glasses-app

| Done-when item | Evidence | Result |
|---|---|---|

Pending device checks (from plan.md, "Pending until the release is on the phone"): 1 pairing card with read-aloud and card-by-voice
on, deny and approve; 2 click and ask, five times; 3 another app in front, locked with the screen on, screen off
(`logcat -s BuddyGlasses`), and audio device set to the glasses (S7: auto picked the Arctis headset); 4 a card in a test chat;
5 click during a call; 6 Tailscale: `/glasses/state` 404; 7 off, on, restart Buddy; 8 an hour of battery. Also: the text size
that fits (`Glasses.MAX_TEXT`), and whether Studio accepts the id `app.buddy.glasses`.

VERDICT: 
