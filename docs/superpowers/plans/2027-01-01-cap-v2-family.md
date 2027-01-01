# Cap v2.0: the family

> Agreed with the owner: one app for the whole family, each phone set up once by a QR code shown on his phone,
> a family board, and a track per learner. First his wife (a beginner: daily life at home and following the
> children's school), then the older children (school support), the youngest later, if at all, as a game. This repo
> is public: no name and no personal detail of the family is written here; those stay in the private data repo.

**Architecture:** one code base; what differs is a `Profile` chosen once per phone. His phone, with no profile
saved, is `OWNER` and behaves exactly as before (same assets, same report and teacher paths).

## Decisions

1. **R66 · Profile.** `Profile` (id, track, addressed as a woman or not, daily goal, report folder, teacher file, who
   the learner is for Claude, section names). Ids are roles, never names: `owner`, `wife`, `child1`, `child2`,
   `child3`. Saved in Prefs; none saved means `owner`.
2. **R67 · Tracks.** Content per track: `assets/content/` is his (`work`), `assets/content/home/` is his wife's
   (lessons from zero about her day: greetings, the maid, the taxi, the supermarket, the pharmacy, the school and the
   children's teachers, the neighbours). Lesson ids: 301 and up for `home`. Same schema and tests as his content.
3. **R68 · Her words.** What the app says to a woman is in the feminine (أنجزتِ، قلتِ، ابدئي). `Txt` strings that
   address the learner become gender-aware; Claude is told how to address the learner.
4. **R69 · Set up by QR.** In his Settings, «إضافة فرد من العائلة»: he picks who, a QR code shows for 2 minutes.
   It holds `cap://setup?d=…` (base64url JSON: profile, keys, key expiry, token, repo, expiry time). Her phone's
   camera opens Cap, which shows what will be set and asks to confirm; a link older than 10 minutes is refused.
   Fallback: «لصق رمز الإعداد» in Settings. Warning on his screen: no screenshot, do not send it.
5. **R70 · Her data apart.** Reports go to `reports/<id>/<week>.json` and the teacher file is `teachers/<id>.json`
   for every profile but `owner` (who keeps `reports/<week>.json` and `teacher.json`). `family.json` lists the
   members; his app writes it when it shows a QR.
6. **R71 · The family board.** On every phone (the family chose to see each other): for each member, today's
   conversation done or not, the streak, this week's minutes, light days, and when the app last sent. Read from
   the reports; nothing private (no mistakes, no conversations).
7. **Review fixes.** The board reads `talkDays` (the days the conversation step was done); a beginner's
   conversations stay gentle (`maxPressure` 1) and her days start at setup; no focus in the beginner's default
   teacher file (all her lessons come round); setup never turns the owner's practised phone into someone else's,
   checks freshness at the touch, and asks again when a code changes the token or the repo.
8. **Weekly teacher per member.** The Sunday review runs for each member of `family.json`, with the track's level
   and tone; the midweek check tells the owner about the whole family.

## Order

- [x] A. Profile, tracks, gender-aware text, per-profile sync paths (R66–R68, R70)
- [x] B. The `home` track content (R67)
- [x] C. QR code and setup link (R69)
- [x] D. Family board (R71)
- [x] E. Review, CI, release; weekly review and midweek check for the family
- [ ] F. The `school` track for the older children (their needs are in the private data repo)
