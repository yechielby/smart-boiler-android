# הדוד שלי · 0.36

[מדריך מהיר בעברית](GUIDE.he.md)

זהו מאגר קוד המקור. הוא אינו כולל APK, מפתחות חיבור או שיוך למכשיר פרטי. בנייה רגילה מאפשרת הדגמה וקריאת מצב מחיבור שהוגדר, אך לא שולחת פקודות למכשיר או משנה תזמונים.

גלגל השיניים בצד שמאל של הכותרת פותח את ההגדרות. ״תזמונים״ נמצא מתחת לפקדים במסך הבית ואינו מופיע בהגדרות. בתצוגה צרה, נמוכה או עם טקסט מוגדל, ״הדלק״ או כפתורי שינוי הזמן ו״כבה עכשיו״ מופיעים מעל החוגה. ייתכן שתידרש גלילה לבחירת זמן או לתזמונים. הודעת ההמתנה נעלמת מעצמה בלי להזיז את הפקדים. כשהמתג מדווח כדולק או שמצבו לא ידוע, ״כיבוי לא מובטח״ פותח את ההסבר המלא בלחיצה. לחצו על ״רענן״ משמאל למצב המתג כדי לבקש דיווח חדש. שעת הרענון ושעת דיווח המתג מוצגות בנפרד. ״מצב הדוד לא ידוע״ אומר שאין דיווח עדכני, גם אם בדיווח האחרון נרשם שהמתג כבוי.

בורר משך החימום נפתח ב־0, כלומר לא נבחר משך והקשת ריקה. קשת ירוקה מציגה את הזמן שנבחר, עד מעגל מלא ב־120 דקות. בהזנה מדויקת מעל 120 דקות מופיע המספר המלא ולצדו ״מעל טווח החוגה״. 30 מימין, 60 למטה ו־90 משמאל. 0 ו־120 נמצאים בראש החוגה, אבל רק 0 מופיע על הסקאלה. כשבוחרים 120, במרכז כתוב 120 ו״שעתיים נבחרו״, ופעולת ההדלקה מציינת 120 דקות. גרירה אינה מדלגת מ־120 ל־0 או להפך. לחצו על אחת הבחירות המהירות, הקישו על המסילה, או גררו את הידית בצעדים של 5 דקות. ״הזנה מדויקת״ או הקשה במרכז החוגה מאפשרות לבחור 1 עד 1440 דקות. הבחירה אינה שולחת פקודה. כדי להפעיל, לחצו בנפרד על ״הדלק״. בחיבור אמיתי, מעל 120 דקות נדרש אישור נוסף.

כשיש ספירה, אותו מסך מראה שעון ונקודה כתומה לזמן שנותר. הנקודה אינה ידית לגרירה. `+` ו־`−` משנים טיימר פעיל ב־5 דקות לפי כללי המתג הקיימים. מעל 120 דקות השעון ממשיך להציג את הזמן המדויק והחוגה מסומנת ״מעל טווח החוגה״. סוף הספירה אינו אישור לכיבוי. במקרה של ספק השתמשו במתג הפיזי.

בהגדרות, ״סוג המכשיר״ משנה רק את השם והסמל במסך הבית. אפשר לבחור בויילר, מזגן, תנור חימום, מאוורר, תאורה, שקע חכם או ״אחר״ עם שם חופשי וגלריה של 20 אייקונים. כל שם ניתן לעריכה. לא מתווספת תמיכה במכשירים אחרים, ולא משתנים מזהה המכשיר, הפקודות או התזמונים.

ב״מצב הדגמה״ כל הכפתורים פעילים, כולל הדלקה, כיבוי, לחיצה ארוכה ו־`+` / `−`. הספירה והמתג המדומה מתעדכנים בטלפון בלבד. המצב מדומה במפורש ואינו קורא נתונים מ־Tuya, שולח פקודות או משנה את הדוד. יציאה מהדגמה אינה מעבירה את הטיימר או את מצב המתג המדומה לדוד.

## תזמונים לפי ימים ושעות

**לכל הדלקה מתוזמנת יש שני כיבויים, והם נשמרים יחד איתה כתזמון אחד ב־Tuya.**

| שכבה | מתי היא מכבה | מה היא מכסה |
|---|---|---|
| ספירה לאחור במתג | בסוף החימום | המתג סופר בעצמו, ולכן היא מיועדת לעבוד גם כשהאינטרנט נופל אחרי ההדלקה |
| כיבוי גיבוי מהענן | 2 דקות אחרי הסוף | הספירה נמחקה או לא פעלה, והמתג מחובר |
| המתג נשאר כבוי כשהחשמל חוזר | אחרי הפסקת חשמל | החימום לא חוזר לפעול לבד |

ההדלקה ושני הכיבויים נמצאים בקבוצה אחת ב־Tuya. לכן הם נשמרים, משתנים, מושבתים ונמחקים יחד, ואין שני תזמונים נפרדים שצריך להתאים. תזמון חימום לא נשמר לפני שהמתג מדווח שהוא נשאר כבוי אחרי הפסקת חשמל.

1. כבו את ״מצב הדגמה״. לפני תזמון החימום הראשון, הדליקו פעם אחת מהמסך הראשי לזמן קצר, כשאתם ליד המתג. כך האפליקציה בודקת שהמתג מקבל הדלקה וספירה בפקודה אחת. עד אז אפשר לשמור רק ״כיבוי בלבד״.
2. פתחו ״תזמונים״ ← ״תזמון חדש״, ובחרו ימים או ״חד־פעמי״ עם תאריך. השעות לפי שעון ישראל.
3. בחרו שעת הדלקה ושעת כיבוי. הכיבוי חייב להיות באותו יום, לא יאוחר מ־23:57. נדרשות לפחות 4 דקות חימום (או זמן ההמתנה שהגדרתם, אם הוא ארוך יותר), ולפחות 5 דקות עד המועד הקרוב.
4. לחצו ״שמירה״ ואשרו. האפליקציה שולחת בקשת שמירה אחת וקוראת את הרשימה כדי לאשר שההדלקה ושני הכיבויים נשמרו. אם לא התקבל אישור, היא מנסה להשבית את התזמון ואומרת זאת.

תזמוני חימום לא יכולים להיפגש, כי הכיבוי של אחד יקטע את השני. צריך להשאיר לפחות 3 דקות ביניהם. אי אפשר למחוק, להשבית או לערוך תזמון בזמן שהוא מחמם; כבו קודם את הדוד. גם כיבוי נפרד שהדלקה אחרת תלויה בו אי אפשר להזיז, להשבית או למחוק לפני שמטפלים בהדלקה. אם שינו את הכיבוי ב־Smart Life, יופיע ״אין כיבוי גיבוי״. תזמון שנוצר מחוץ לאפליקציה בצורה שאינה מוכרת מוצג לקריאה בלבד.

**תזמונים מגרסה 0.32 ומטה** ממשיכים לפעול ומסומנים ״תזמון בשיטה הישנה״. ״המרה לתזמון אחד״ שומרת ומאמתת קודם את התזמון החדש, ורק אז מוחקת את ההדלקה הישנה ואחריה את הכיבוי הישן. ההמרה אפשרית רק כשהמתג מדווח ככבוי. הדלקה ישנה אפשר להשבית, אבל לא להפעיל מחדש.

**מה עדיין יכול להשתבש**

- ההדלקה מגיעה מהענן. אם המתג לא מחובר באותו רגע, לא תהיה הדלקה.
- אם גם הספירה לא פעלה וגם המתג מנותק מהענן, הדוד עלול להישאר דולק.
- בלילה של מעבר שעון, כיבוי הגיבוי של תזמון שבועי שחוצה את שעת המעבר עלול להגיע בזמן אחר מהמתוכנן.
- אף אפליקציה לא יכולה לכבות מתג שהממסר שלו נתקע במצב דולק. לזה נדרשים מתג תקין או הגנה חשמלית נפרדת.
- שמירה, שינוי, השבתה ומחיקה של קבוצה כזאת נבדקו מול שרת Tuya, בלי שהתזמון הופעל. הפעולה של המתג עצמו במועד התזמון ואחרי הפסקת חשמל עוד לא נבדקה. את התזמון הראשון בדקו כשאתם ליד המתג.

ב״יומן 24 שעות״ מוצגים בנפרד תזמונים שהופעלו (סוג 10) ודיווחי המתג (סוג 7). דיווח של המתג אינו מדידה של גוף החימום.

## התקנה ובדיקה ראשונה

- אם קובץ ההתקנה של 0.36 חתום באותו מפתח כמו הגרסה שמותקנת אצלכם, אפשר לעדכן בלי להסיר דבר. אם החתימה שונה, ודאו שיש לכם גישה ל־Access ID, ל־Access Secret ול־Device ID לפני הסרתה. הסרה מוחקת פרטים מקומיים, אבל לא תזמונים שכבר נשמרו ב־Tuya. אל תשלחו את ה־Access Secret בהודעה.
- בהתקנה חדשה האפליקציה נפתחת במצב הדגמה. אחרי הזנת הפרטים כבו את ההדגמה, רעננו את מצב המתג והשוו אותו למתג הפיזי. פתחו גם את רשימת התזמונים ובדקו שאין פקודות לא צפויות.
- הדליקו מהמסך הראשי לכמה דקות, הישארו ליד המתג, וודאו שהוא נכבה בסוף הספירה. לאחר מכן נסו תזמון חד־פעמי של 5 דקות, לפחות 10 דקות מראש, והישארו ליד המתג גם בהדלקה וגם בכיבוי. אם הכיבוי לא התרחש, כבו במתג הפיזי ואל תסתמכו על תזמונים. אל תבדקו בכוונה תקלת אינטרנט על דוד מחובר.

## פקודות וסיכונים

כל החיבור הוא HTTPS אל `openapi.tuyaeu.com` בלבד. כל פעולה מתחילה בקבלת אסימון (`GET /v1.0/token?grant_type=1`) ואז בקשות לאותו מתג. קריאה: `GET /v2.0/cloud/thing/{id}/shadow/properties`. כתיבה: `POST /v2.0/cloud/thing/{id}/shadow/properties/issue`, עם `properties` כמחרוזת JSON שמכילה ערך אחד, או הדלקה וספירה יחד. הרשאת כתיבה בקוד מוגבלת למזהה המתג שעבורו הגרסה נבנתה. יחידת הטיימר היא שניות. מפתחות החיבור מוצפנים בטלפון, ללא גיבוי, והסוד עצמו אינו נשלח. היומן המקומי מציג נתיב כללי ותוצאת בקשה בלבד, לא מפתחות, אסימונים או תוכן בקשה.

| פעולה | סדר הכתיבות והאימות |
|---|---|
| הדלק למשך שנבחר | קריאה חדשה: המתג מדווח ככבוי, הטיימר מדווח כאפס, וההמתנה הסתיימה. כותב בבקשה אחת `switch_1=true` יחד עם `countdown_1` לפי מספר הדקות כפול 60, ודורש דיווח חדש של שניהם. אם הטיימר לא דווח, שולח אותו שוב בנפרד ובודק. אם פקודה או אימות נכשלים, מנסה מיד `switch_1=false`, ומתריע. שולח `countdown_1=0` ומאמת אותו רק אחרי דיווח כיבוי חדש, כדי שלא להסיר כיבוי אפשרי כשהמתג עדיין עשוי להיות דולק. |
| `+` הוסף 5 דקות | קריאה חדשה חייבת להראות מתג דולק וטיימר תקף. כותב `countdown_1` בערך הזמן שנותר לפי הדיווח, בשניות מעוגלות מעלה, ועוד 300 שניות. מאמת דיווח חדש של הערך ומוודא שלא דווח שינוי במתג. אם המתג כבוי, לא מאריך ומנסה לבטל טיימר שנמצא; בטווח 15 השניות האחרונות אינו מאריך. אם אין טיימר תקף, לא מחמש טיימר חדש. |
| `−` הורד 5 דקות | קריאה חדשה חייבת להראות מתג דולק וטיימר תקף. אם נשארת דקה לפחות אחרי ההפחתה, כותב את הזמן שנותר פחות 300 שניות ומאמת דיווח חדש. אם יישאר פחות מדקה, לא כותב טיימר קצר או שלילי. במקום זאת מציע כיבוי לאישור. לאחר אישור קורא שוב ורק אם התנאים עדיין מתקיימים וזמן ההמתנה הסתיים, מבקש כיבוי, מאמת דיווח כיבוי ורק אז מבטל טיימר. ביטול האישור משאיר את הטיימר ללא שינוי. |
| כבה עכשיו | קריאה חדשה, בדיקת ההמתנה, כתיבת `switch_1=false`, אימות דיווח כיבוי ואז `countdown_1=0` ואימות ביטול. לחיצה ארוכה עוקפת את ההמתנה לפני כיבוי בלבד. כיבוי אמיתי או ניסיון שתוצאתו לא ברורה חוסמים הדלקה נוספת במשך זמן ההמתנה; בקשת כיבוי כפולה כשכבר דווח כבוי אינה מתחילה את ההמתנה מחדש. ברירת מחדל: 4 דקות לשני הכיוונים, ניתנת לשינוי בהגדרות. |

בעת מעקב, האפליקציה בודקת בערך כל 10 שניות כל עוד היא פתוחה, ומחכה יותר לאחר תקלת חיבור. אם מדווח כיבוי עם טיימר, היא מנסה לבטל אותו; אם הספירה נעלמת כשהמתג עדיין מדווח כדולק או שאין דיווח, מוצגת התראה ונעשה ניסיון להשמיע צליל, בכפוף להגדרות המכשיר. מצב הדגמה עוצר את כל הבקשות והמעקב; אינו מכבה את הדוד או מבטל טיימר במתג.

אובדן חשמל, רשת או סגירת האפליקציה עלולים למנוע אימות וכיבוי. סוף הספירה עשוי להפוך את מצב המתג, לא לכפות כיבוי. שינוי חיצוני בין קריאה לכתיבה עלול לבטל טיימר או להשאיר טיימר שידליק את הדוד בהמשך. קריאת Tuya מראה את מה שהמתג דיווח לענן, לא בדיקה פיזית. מגבלת ארבע הדקות חלה רק על פקודות האפליקציה. האפליקציה משנה את הגדרת החזרה לאחר הפסקת חשמל רק אחרי לחיצה ואישור במסך התזמונים. תזמונים משתנים רק אחרי אישור במסך התזמונים.

## English reference

**Install.** This repository contains source only. An APK with the same signing certificate as the installed version can update it in place. A signing mismatch requires removing the old app first; confirm you can enter the connection details again. Uninstalling clears phone data, not the schedules on Tuya. Never send the secret in chat.

**Home.** The gear at the upper left opens Settings. Schedules is below the controls on Home. Start or the active countdown adjustments and Turn off now always sit below the dial. On short or narrow screens they stay pinned at the bottom while the page scrolls, so the dial, presets or Schedules may need scrolling. A brief cooldown notice leaves the controls in place. When the switch is reported ON or its state is unknown, tap the visible shutdown warning for details. Refresh is labeled next to the status. A stale report leaves the state unknown; the last report and refresh times stay distinct.

**Choose a duration.** The picker starts at 0 with no fill, meaning no selection, not OFF. A green arc fills clockwise to the selected duration. At 120 minutes or above the ring is full, with exact minutes and an over-range label when needed. The dial is symmetric, with 0 at twelve o'clock, 30 at three, 60 at six, and 90 at nine. At the shared top position, the main value, selected preset, and Start text distinguish 120 from 0; dragging across the top never jumps to the opposite endpoint. Drag or tap the track in five-minute steps, or use the presets. Exact entry or tapping the center still accepts 1 to 1,440 minutes. Selection never sends a command. Press Start separately; live durations above 120 minutes require confirmation. An active countdown uses the same dial, a non-draggable orange dot and the existing five-minute adjustment actions. The estimated countdown ending does not confirm OFF.

**Display name and icon.** Settings → Device type offers six presets and Other. Other has a custom name and twenty icons. These choices are cosmetic only and do not add device compatibility or change commands.

**Schedules.** Every scheduled start has two independent cutoffs, saved with it as one Tuya timer group. The ON task carries `switch=true` and `countdown_1=<seconds>`, so the switch counts down by itself. A second task in the same group sends a plain `switch=false` two minutes after the countdown ends. Tuya creates, changes, disables and deletes the group as a whole, so the cutoffs cannot be separated by the app. The backup comes after the countdown because an earlier OFF would leave the countdown running.

The app saves a heating schedule only when the switch reports `relay_status=off`, meaning it stays off when power returns. A button on the schedules screen sets that. OFF-only schedules are a single `switch=false`. Choose weekly days or a one-off date in Israel time; the window must end by 23:57 on the same day. Saving is one write between two list reads. If the list does not confirm the start and both cutoffs, the app tries to disable the group and says so. Heating windows may not meet, backup included. A schedule cannot be changed while it is heating unless the switch reports OFF. A standalone OFF cannot be moved, disabled or deleted while it is the first OFF to follow a start that has no cutoffs of its own.

Heating schedules can be saved only after one manual start has shown that this switch accepts ON and its countdown in one message. Timers the app does not understand are read-only. Pairs saved by 0.32 or older keep working, are marked as old, and can be converted: the new timer is saved and confirmed first, then the old ON is deleted, then the old OFF.

**First use.** Compare the reported state to the physical switch. Start manually for a few minutes and stay until the countdown turns it off. Then try one short one-off schedule while next to the switch. Creating, changing, disabling and deleting such a group was checked against the Tuya server; the trial timers were deleted before they ran. What the physical switch does when such a timer fires has not been checked yet. The tests in this repository use simulated devices and mocked Tuya responses.

**Limits.** A cloud timer fires only if the switch is online. If the countdown fails and the switch is also offline when the backup is sent, heating can continue. On a clock-change night, the backup of a weekly schedule that spans the change can arrive at the wrong time. No app can turn off a relay that is stuck closed. This is not a safety device. Use the physical switch if unsure. Old and new cloud schedules do not stop in Demo or when uninstalling. This app cannot see all Smart Life routines. The app uses the classic `/v1.0/devices/{device_id}/timers` family, category `scheduleCategory` and boolean `switch`, with group-level writes. The countdown code comes from `GET /v1.0/devices/{device_id}/functions`. No new Android permissions or phone alarms.

For manual controls, the app uses Tuya Central Europe: token GET, device-reported properties GET, and the documented property `/issue` POST. A timed start is a read, one message with `switch_1=true` and `countdown_1` equal to the selected minutes × 60, then fresh readback of both. If only the countdown is missing, it is sent once more by itself. If any step fails after the first write may have been sent, the app immediately attempts OFF and raises an alarm. It only clears the timer after reported OFF, so a possible cutoff is not removed while the relay may still be ON. The clock-side + and − controls read first, then write the reported remaining time plus or minus 300 seconds and check a new report. If subtraction would leave less than one minute, it instead offers OFF for explicit confirmation, checks the state again and respects the cooldown before sending OFF. In Demo, all buttons work against a local simulation and make no network requests. Normal OFF checks the cooldown first; long press skips the wait before OFF only. Neither cloud reports nor the countdown promise a physical cutoff. The app's foreground watch and phone alarm are not independent safety devices. The public test suite does not send live device commands. Inspect reported OFF against the physical switch before ever relying on timed cutoff.

- [Tuya Timing Management (Smart Life)](https://developer.tuya.com/en/docs/cloud/timing-management?id=K95zu050h5m53)
- [Tuya Timer Service (several commands in one timer)](https://developer.tuya.com/en/docs/iot/timer-server?id=K9wj2m80wnpc6)
- [Tuya Get Operation Log](https://developer.tuya.com/en/docs/cloud/bdc1e6f858?id=Kcp2l3tqdozts)
- [Tuya Send Property](https://developer.tuya.com/en/docs/cloud/c057ad5cfd?id=Kcp2kxdzftp91)
- [Tuya Device Control and device reports](https://developer.tuya.com/en/docs/cloud/device-control?id=Kcp2kw3cukaiz)

## Code map

| File | Role |
|---|---|
| `Schedule` | One timer group: start, two cutoffs, times, days, validation, Tuya JSON in and out |
| `ScheduleRules` | Windows that meet, warnings and recognising old pairs |
| `ScheduleService` | Save, convert, enable, delete, each confirmed by reading the list |
| `ScheduleScreens` | Schedule list, form and log |
| `BoilerControl` | Manual start, adjust and stop sequences |
| `TuyaClient` | Signing, allowed routes, requests |
| `MainActivity`, `UiActivity`, `ClockRing` | Home and settings, shared view helpers, the dial |

## Build and signing

The public source contains no device-specific binding. A default build can run Demo and read status from a configured connection, but it cannot send relay commands or use the device’s scheduling API. For a private build with remote controls, supply `BOILER_CONTROL_DEVICE_FILE` as the path to a local file containing the validated device identifier on one line; keep the file outside the checkout and never share an APK that embeds it publicly. Connection secrets and signing materials remain separate.

Requires JDK 17, Android platform API 35 and Android Build Tools 35. Set `ANDROID_SDK_ROOT` and, if needed, `ANDROID_BUILD_TOOLS`. Run `bash qa/fetch-dependencies.sh` once to fetch pinned AndroidX Test dependencies from Google Maven. Then run `mvn -f qa/pom.xml test` for mocked Tuya, control-sequence, and rendered-screen tests. To save test images, pass `-Dboiler.screenshots.dir=PATH`; the default is not to write PNG files. `build-preview.sh` builds the `il.boiler.preview` package. It requires `BOILER_SIGNING_KEY` (PKCS#12, alias `boiler`) and `BOILER_SIGNING_PASSFILE` (password file). Keep both outside the source tree; neither is included. Use the same signing certificate for updates. Developers using a different key will need a separate install. Set `BOILER_UNSIGNED=1` to build an aligned unsigned APK without a key.
