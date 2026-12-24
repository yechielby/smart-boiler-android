# הדוד שלי · 0.27

[מדריך מהיר בעברית](GUIDE.he.md)

זהו מאגר קוד המקור. הוא אינו כולל APK, מפתחות חיבור או שיוך למכשיר פרטי. בנייה רגילה מאפשרת הדגמה וקריאת מצב מחיבור שהוגדר, אך לא שולחת פקודות למכשיר או משנה תזמונים.

גלגל השיניים בצד שמאל של הכותרת פותח את ההגדרות. ״תזמונים״ נמצא מתחת לפקדים במסך הבית ואינו מופיע בהגדרות. בתצוגה צרה, נמוכה או עם טקסט מוגדל, ״הדלק״ או כפתורי שינוי הזמן ו״כבה עכשיו״ מופיעים מעל החוגה. ייתכן שתידרש גלילה לבחירת זמן או לתזמונים. הודעת ההמתנה נעלמת מעצמה בלי להזיז את הפקדים. כשהמתג מדווח כדולק או שמצבו לא ידוע, ״כיבוי לא מובטח״ פותח את ההסבר המלא בלחיצה. לחצו על ״רענן״ משמאל למצב המתג כדי לבקש דיווח חדש. שעת הרענון ושעת דיווח המתג מוצגות בנפרד. ״מצב הדוד לא ידוע״ אומר שאין דיווח עדכני, גם אם בדיווח האחרון נרשם שהמתג כבוי.

בורר משך החימום נפתח ב־0, כלומר לא נבחר משך והקשת ריקה. קשת ירוקה מציגה את הזמן שנבחר, עד מעגל מלא ב־120 דקות. בהזנה מדויקת מעל 120 דקות מופיע המספר המלא ולצדו ״מעל טווח החוגה״. 30 מימין, 60 למטה ו־90 משמאל. 0 ו־120 נמצאים בראש החוגה, אבל רק 0 מופיע על הסקאלה. כשבוחרים 120, במרכז כתוב 120 ו״שעתיים נבחרו״, ופעולת ההדלקה מציינת 120 דקות. גרירה אינה מדלגת מ־120 ל־0 או להפך. לחצו על אחת הבחירות המהירות, הקישו על המסילה, או גררו את הידית בצעדים של 5 דקות. ״הזנה מדויקת״ או הקשה במרכז החוגה מאפשרות לבחור 1 עד 1440 דקות. הבחירה אינה שולחת פקודה. כדי להפעיל, לחצו בנפרד על ״הדלק״. בחיבור אמיתי, מעל 120 דקות נדרש אישור נוסף.

כשיש ספירה, אותו מסך מראה שעון ונקודה כתומה לזמן שנותר. הנקודה אינה ידית לגרירה. `+` ו־`−` משנים טיימר פעיל ב־5 דקות לפי כללי המתג הקיימים. מעל 120 דקות השעון ממשיך להציג את הזמן המדויק והחוגה מסומנת ״מעל טווח החוגה״. סוף הספירה אינו אישור לכיבוי. במקרה של ספק השתמשו במתג הפיזי.

בהגדרות, ״סוג המכשיר״ משנה רק את השם והסמל במסך הבית. אפשר לבחור בויילר, מזגן, תנור חימום, מאוורר, תאורה, שקע חכם או ״אחר״ עם שם חופשי וגלריה של 20 אייקונים. כל שם ניתן לעריכה. לא מתווספת תמיכה במכשירים אחרים, ולא משתנים מזהה המכשיר, הפקודות או התזמונים.

ב״מצב הדגמה״ כל הכפתורים פעילים, כולל הדלקה, כיבוי, לחיצה ארוכה ו־`+` / `−`. הספירה והמתג המדומה מתעדכנים בטלפון בלבד. המצב מדומה במפורש ואינו קורא נתונים מ־Tuya, שולח פקודות או משנה את הדוד. יציאה מהדגמה אינה מעבירה את הטיימר או את מצב המתג המדומה לדוד.

## תזמונים לפי ימים ושעות

ב־0.22, כיבוי שמופיע בשני הממשקים עם אותו מזהה ופרטים תואמים נספר פעם אחת. אף הדלקה ישנה לא מקבלת פטור מהבדיקה. להשלמת כיבוי פעיל ובודד שנוצר באפליקציה בחרו ״הוספת הדלקה לכיבוי זה״, הגדירו שעת הדלקה ואשרו. שעת הכיבוי והימים נשארים ללא שינוי. אם השמירה לא אומתה, בדקו את שתי הרשימות לפני ניסיון נוסף. תוקן גם סדר הפרמטרים בבקשת היומן שגרם לשגיאה 1004.

1. כבו את ״מצב הדגמה״, ואז פתחו ״תזמונים״ במסך הבית ← ״תזמון חדש״.
2. בחרו ימים לתזמון שבועי, או הפעילו ״חד־פעמי״ ובחרו תאריך. השעות לפי שעון ישראל. לתזמון כיבוי ללא הדלקה הפעילו ״כיבוי בלבד״.
3. כדי לתזמן הדלקה, בחרו גם שעת כיבוי מאוחרת יותר **באותו יום**. נדרשות לפחות 4 דקות בין הדלקה לכיבוי (או זמן ההמתנה שהגדרתם, אם הוא ארוך יותר). מועד קרוב מ־5 דקות לא יישמר. התנגשות מזוהה יכולה לחסום שמירת זוג.
4. בחרו ״שמירה ב־Tuya״ ואשרו. אם חסר פרט או שאי אפשר לשמור, חלון בעברית מסביר מיד מה לתקן, והטיוטה נשארת פתוחה כל עוד לא נשלחה בקשת שינוי. האפליקציה קוראת רשימה טרייה, שומרת ובודקת את הכיבוי לפני שהיא מבקשת הדלקה. ״נשמר ב־Tuya״ פירושו שהשינוי נמצא ברשימה שקראנו מהשרת, לא שהמתג פעל. אם השינוי לא אומת במלואו, **אל תלחצו שוב לפני בדיקת הרשימה**. ייתכן שנשמר רק חלק מהזוג.

**מה השתנה ב־0.20:** האפליקציה קוראת וכותבת ברשימת התזמונים המשותפת עם Smart Life, תחת המתג. תזמוני Device Timer שנשמרו מגרסאות קודמות נשארים בענן ואינם מועתקים או משתנים. הם מוצגים בנפרד לקריאה בלבד. אם יש הדלקה ישנה פעילה, או שאי אפשר לוודא מה נשאר ברשימה הישנה, האפליקציה חוסמת שמירה או הפעלה של הדלקה חדשה. השביתו רק הדלקות ישנות שכוונתכם להחליף דרך Device Timer ב־Tuya, השאירו כיבויים שעדיין דרושים, ורעננו לפני יצירת התזמון החלופי. התקנה או מצב הדגמה אינם משביתים תזמונים קיימים.

אפשר לערוך תזמונים נתמכים ולהפעיל או להשבית קבוצות מתאימות. העריכה מציגה את הזמנים לפני ואחרי. שינוי שעת כיבוי בלבד לא משכתב את שעת ההדלקה, אך ייתכן שהאפליקציה תשבית זמנית את ההדלקה, תוודא את הכיבוי החדש ורק אז תחזיר את ההדלקה. ״השבתת הדלקה בלבד״ משאירה את הכיבוי. גרסה 0.21 מוסיפה מחיקה מפורשת של תזמון יחיד. מחיקת הדלקה של זוג משאירה את הכיבוי. כיבוי עצמאי ניתן למחיקה רק כשלא זוהתה הדלקה שעלולה להזדקק לו וכאשר התקבל דיווח שהמתג כבוי והטיימר באפס. לאחר המחיקה האפליקציה מוודאת שהקבוצה הנבחרת נעלמה ושיתר הקבוצות לא השתנו. אין מחיקה אוטומטית במסגרת עריכה. ערכו ב־Smart Life קבוצות עם מספר שורות או תזמון עם התראות. אחרי שינוי חלקי או לא ברור, בדקו את שתי הרשימות לפני ניסיון נוסף. אם משנים מסוג שבועי לחד־פעמי או להפך, השביתו את ההדלקה הישנה לפני יצירת תזמון חדש.

**Tuya שולחת את ההדלקה ואת הכיבוי בנפרד.** אם ההדלקה תצליח והכיבוי לא יגיע, הדוד עלול להישאר דולק. האפליקציה לא מוסיפה כיבוי גיבוי עצמאי. במקרה תקלה כבו במתג הפיזי ובדקו שאין תזמון נוסף שעלול להדליק שוב. אפשר לנסות גם דרך Smart Life אם המתג מחובר, אבל זו אינה הגנה מפני תקלה ברשת. תזמוני ענן לא דורשים שהטלפון יישאר פתוח; אין הבטחה שהם ירוצו כשהמתג עצמו לא מחובר.

ב״יומן ביצוע ודיווחי מתג״ מוצגים בנפרד אירועי תזמון (סוג 10) ודיווחי דולק/כבוי של המתג (סוג 7) מתוך 24 השעות האחרונות. אם Tuya מודיעה שיש עוד תוצאות, היומן מסומן כחלקי. אירוע ודיווח סמוכים בזמן אינם מוכיחים שהאירוע גרם לשינוי או שהמתג פעל פיזית.

## התקנה ובדיקה ראשונה

- **אם מותקנת גרסה 0.17 עד 0.26, התקינו את גרסה 0.27 שנחתמה באותו מפתח מעליה, בלי להסיר דבר.** החתימה זהה וההגדרות ופרטי החיבור נשארים. אם מותקנת גרסה ישנה יותר עם חתימה אחרת, ודאו שיש לכם גישה ל־Access ID, ל־Access Secret ול־Device ID לפני הסרתה. הסרה מוחקת פרטים מקומיים, אבל לא תזמונים שכבר נשמרו ב־Tuya. אל תשלחו את ה־Access Secret בהודעה.
- בהתקנה חדשה האפליקציה נפתחת במצב הדגמה. אחרי הזנת הפרטים כבו את ההדגמה, רעננו את מצב המתג והשוו אותו למתג הפיזי. פתחו גם את רשימת התזמונים ובדקו שאין פקודות לא צפויות.
- נסו תחילה **כיבוי חד־פעמי בלבד**, לפחות 10 דקות מראש, וודאו שהוא מופיע בשתי האפליקציות. בדקו תחילה השבתה, עריכה והפעלה מחדש של תזמון כיבוי בלבד מול הרשימה ב־Smart Life. לאחר מכן, בדקו זוג חד־פעמי עם לפחות 5 דקות בין הדלקה לכיבוי. הישארו ליד המתג הפיזי בשני המועדים. ודאו שהוא אכן נכבה, ואז השוו ליומן. אם הכיבוי לא התרחש, כבו במתג הפיזי ואל תסתמכו על תזמון חוזר. אל תבדקו בכוונה תקלת אינטרנט על דוד מחובר.

## פקודות וסיכונים

כל החיבור הוא HTTPS אל `openapi.tuyaeu.com` בלבד. כל פעולה מתחילה בקבלת אסימון (`GET /v1.0/token?grant_type=1`) ואז בקשות לאותו מתג. קריאה: `GET /v2.0/cloud/thing/{id}/shadow/properties`. כתיבה: `POST /v2.0/cloud/thing/{id}/shadow/properties/issue`, עם `properties` כמחרוזת JSON שמכילה ערך אחד. הרשאת כתיבה בקוד מוגבלת למזהה המתג שעבורו הגרסה נבנתה. יחידת הטיימר היא שניות. מפתחות החיבור מוצפנים בטלפון, ללא גיבוי, והסוד עצמו אינו נשלח. היומן המקומי מציג נתיב כללי ותוצאת בקשה בלבד, לא מפתחות, אסימונים או תוכן בקשה.

| פעולה | סדר הכתיבות והאימות |
|---|---|
| הדלק למשך שנבחר | קריאה חדשה: המתג מדווח ככבוי, הטיימר מדווח כאפס, וההמתנה הסתיימה. כותב `switch_1=true`, מיד אחר כך `countdown_1` לפי מספר הדקות כפול 60. דורש דיווח חדש של הדלקה ושל טיימר תואם. אם פקודה או אימות נכשלים, מנסה מיד `switch_1=false`, ומתריע. שולח `countdown_1=0` ומאמת אותו רק אחרי דיווח כיבוי חדש, כדי שלא להסיר כיבוי אפשרי כשהמתג עדיין עשוי להיות דולק. |
| `+` הוסף 5 דקות | קריאה חדשה חייבת להראות מתג דולק וטיימר תקף. כותב `countdown_1` בערך הזמן שנותר לפי הדיווח, בשניות מעוגלות מעלה, ועוד 300 שניות. מאמת דיווח חדש של הערך ומוודא שלא דווח שינוי במתג. אם המתג כבוי, לא מאריך ומנסה לבטל טיימר שנמצא; בטווח 15 השניות האחרונות אינו מאריך. אם אין טיימר תקף, לא מחמש טיימר חדש. |
| `−` הורד 5 דקות | קריאה חדשה חייבת להראות מתג דולק וטיימר תקף. אם נשארת דקה לפחות אחרי ההפחתה, כותב את הזמן שנותר פחות 300 שניות ומאמת דיווח חדש. אם יישאר פחות מדקה, לא כותב טיימר קצר או שלילי. במקום זאת מציע כיבוי לאישור. לאחר אישור קורא שוב ורק אם התנאים עדיין מתקיימים וזמן ההמתנה הסתיים, מבקש כיבוי, מאמת דיווח כיבוי ורק אז מבטל טיימר. ביטול האישור משאיר את הטיימר ללא שינוי. |
| כבה עכשיו | קריאה חדשה, בדיקת ההמתנה, כתיבת `switch_1=false`, אימות דיווח כיבוי ואז `countdown_1=0` ואימות ביטול. לחיצה ארוכה עוקפת את ההמתנה לפני כיבוי בלבד. כיבוי אמיתי או ניסיון שתוצאתו לא ברורה חוסמים הדלקה נוספת במשך זמן ההמתנה; בקשת כיבוי כפולה כשכבר דווח כבוי אינה מתחילה את ההמתנה מחדש. ברירת מחדל: 4 דקות לשני הכיוונים, ניתנת לשינוי בהגדרות. |

בעת מעקב, האפליקציה בודקת בערך כל 10 שניות כל עוד היא פתוחה, ומחכה יותר לאחר תקלת חיבור. אם מדווח כיבוי עם טיימר, היא מנסה לבטל אותו; אם הספירה נעלמת כשהמתג עדיין מדווח כדולק או שאין דיווח, מוצגת התראה ונעשה ניסיון להשמיע צליל, בכפוף להגדרות המכשיר. מצב הדגמה עוצר את כל הבקשות והמעקב; אינו מכבה את הדוד או מבטל טיימר במתג.

אין פעולה אחת שמחברת בין הדלקה לטיימר. אובדן חשמל, רשת או סגירת האפליקציה עלולים למנוע אימות וכיבוי. סוף הספירה עשוי להפוך את מצב המתג, לא לכפות כיבוי. שינוי חיצוני בין קריאה לכתיבה עלול לבטל טיימר או להשאיר טיימר שידליק את הדוד בהמשך. קריאת Tuya מראה את מה שהמתג דיווח לענן, לא בדיקה פיזית. מגבלת ארבע הדקות חלה רק על פקודות האפליקציה. האפליקציה לא משנה את הגדרות החזרה לאחר הפסקת חשמל. תזמונים משתנים רק אחרי אישור במסך התזמונים.

## English reference

**Install.** A v0.27 APK signed with the same certificate as v0.17 through v0.26 can update those versions in place. Keep the old app installed to retain credentials and settings. This source repository does not distribute an APK. If installing over a version earlier than v0.17 and Android reports a signature mismatch, make sure you can retrieve the Access ID, Access Secret and Device ID before uninstalling the older version. Uninstalling removes local data, not Tuya server schedules. Never send the secret in chat.

**Home.** The gear at the upper left opens Settings. Schedules is below the controls on Home. In the compact layout, Start or the active countdown adjustments and Turn off now sit above the dial. Short screens and large text may still need scrolling for presets or Schedules. A brief cooldown notice leaves the controls in place. When the switch is reported ON or its state is unknown, tap the visible shutdown warning for details. Refresh is labeled next to the status. A stale report leaves the state unknown; the last report and refresh times stay distinct.

**Choose a duration.** The picker starts at 0 with no fill, meaning no selection, not OFF. A green arc fills clockwise to the selected duration. At 120 minutes or above the ring is full, with exact minutes and an over-range label when needed. The dial is symmetric, with 0 at twelve o'clock, 30 at three, 60 at six, and 90 at nine. At the shared top position, the main value, selected preset, and Start text distinguish 120 from 0; dragging across the top never jumps to the opposite endpoint. Drag or tap the track in five-minute steps, or use the presets. Exact entry or tapping the center still accepts 1 to 1,440 minutes. Selection never sends a command. Press Start separately; live durations above 120 minutes require confirmation. An active countdown uses the same dial, a non-draggable orange dot and the existing five-minute adjustment actions. The estimated countdown ending does not confirm OFF.

**Display name and icon.** Settings → Device type offers six presets and Other. Other has a custom name and twenty icons. These choices are cosmetic only and do not add device compatibility or change commands.

**Schedules.** Home → Schedules → New schedule. Pick weekly days or a one-off date in Israel time. An ON needs a verified OFF later the same day, with at least four minutes between them or the longer configured cooldown. OFF-only is available. Allow at least five minutes' lead time. v0.20 uses the device's shared Smart Life timing list. The previous Device Timer list is separate and read-only. Existing old timers are not copied or changed. Old active or uncertain ON entries block new or re-enabled starts. In Tuya Device Timer, disable only the old starts you intend to replace and preserve any OFF still needed; then refresh.

**Change or disable a timer.** Edit shows before and after. Changing only OFF does not rewrite ON time, but the app may pause the start before changing the OFF and re-enable it after verifying the OFF. Disabling a pair leaves its OFF enabled. Groups with multiple entries and time edits for reminders should be managed in Smart Life. v0.21 adds explicit, confirmed deletion of one eligible group at a time. Deleting a paired start leaves its OFF. Deleting a standalone OFF requires a valid OFF/zero-countdown report and no unresolved dependent starts. The app verifies that the selected group disappeared and that other groups are unchanged. Edits never silently delete an old group. Deletion uses the documented classic category/group route and was mock-tested only. If a save or edit is unclear, refresh both lists before retrying.

**First use.** Compare the reported state to the physical switch. Start with OFF-only at least ten minutes ahead. Check it in both apps, then check the physical result. Use only an OFF timer for your first disable, edit and re-enable checks against Smart Life. Only then consider a short one-off pair while next to the physical switch for both events. If OFF is missed, use the physical switch and do not rely on recurring schedules. The tests in this repository use simulated devices and mocked Tuya responses. Timing events (type 10), relay reports (type 7) and physical operation are separate evidence.

**Limits.** Tuya handles ON and OFF independently; if OFF fails the boiler can stay on. The app supplies no independent cutoff. Use the physical switch if unsure. Smart Life may help only if the device is connected. Old and new cloud schedules do not stop in Demo or when uninstalling. This app cannot see all Smart Life routines. The app uses the classic `/v1.0/devices/{device_id}/timers` family, category `scheduleCategory` and boolean `switch`, with group-level writes; the previous v2 timer API is GET-only. No new Android permissions or phone alarms.

For manual controls, the app uses Tuya Central Europe: token GET, device-reported properties GET, and the documented property `/issue` POST. A timed start is a read, `switch_1=true`, `countdown_1` equal to the selected minutes × 60, then fresh readback of both. If any step fails after the first write may have been sent, the app immediately attempts OFF and raises an alarm. It only clears the timer after reported OFF, so a possible cutoff is not removed while the relay may still be ON. The clock-side + and − controls read first, then write the reported remaining time plus or minus 300 seconds and check a new report. If subtraction would leave less than one minute, it instead offers OFF for explicit confirmation, checks the state again and respects the cooldown before sending OFF. In Demo, all buttons work against a local simulation and make no network requests. Normal OFF checks the cooldown first; long press skips the wait before OFF only. Neither cloud reports nor the countdown promise a physical cutoff. The app's foreground watch and phone alarm are not independent safety devices. The public test suite does not send live device commands. Inspect reported OFF against the physical switch before ever relying on timed cutoff.

- [Tuya Timing Management (Smart Life)](https://developer.tuya.com/en/docs/cloud/timing-management?id=K95zu050h5m53)
- [Tuya Device Timer (previous app versions)](https://developer.tuya.com/en/docs/cloud/device-timer?id=Kconlsdnhs0u3)
- [Tuya Get Operation Log](https://developer.tuya.com/en/docs/cloud/bdc1e6f858?id=Kcp2l3tqdozts)
- [Tuya Send Property](https://developer.tuya.com/en/docs/cloud/c057ad5cfd?id=Kcp2kxdzftp91)
- [Tuya Device Control and device reports](https://developer.tuya.com/en/docs/cloud/device-control?id=Kcp2kw3cukaiz)

## Build and signing

The public source contains no device-specific binding. A default build can run Demo and read status from a configured connection, but it cannot send relay commands or use the device’s scheduling API. For a private build with remote controls, supply `BOILER_CONTROL_DEVICE_FILE` as the path to a local file containing the validated device identifier on one line; keep the file outside the checkout and never share an APK that embeds it publicly. Connection secrets and signing materials remain separate.

Requires JDK 17, Android platform API 35 and Android Build Tools 35. Set `ANDROID_SDK_ROOT` and, if needed, `ANDROID_BUILD_TOOLS`. Run `bash qa/fetch-dependencies.sh` once to fetch pinned AndroidX Test dependencies from Google Maven. Then run `mvn -f qa/pom.xml test` for mocked Tuya, control-sequence, and rendered-screen tests. To save test images, pass `-Dboiler.screenshots.dir=PATH`; the default is not to write PNG files. `build-preview.sh` builds the `il.boiler.preview` package. It requires `BOILER_SIGNING_KEY` (PKCS#12, alias `boiler`) and `BOILER_SIGNING_PASSFILE` (password file). Keep both outside the source tree; neither is included. Use the same signing certificate for updates. Developers using a different key will need a separate install. Set `BOILER_UNSIGNED=1` to build an aligned unsigned APK without a key.
