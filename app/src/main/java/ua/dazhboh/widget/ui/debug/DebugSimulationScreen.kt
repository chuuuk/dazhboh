package ua.dazhboh.widget.ui.debug

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ua.dazhboh.widget.BuildConfig
import ua.dazhboh.widget.R
import ua.dazhboh.widget.data.logic.TimeUtils
import ua.dazhboh.widget.data.logic.UiStateMapper
import ua.dazhboh.widget.data.model.DaySchedule
import ua.dazhboh.widget.data.model.NextInfo
import ua.dazhboh.widget.data.model.PowerState
import ua.dazhboh.widget.data.model.ScheduleBundle
import ua.dazhboh.widget.data.model.State
import ua.dazhboh.widget.data.model.WidgetThemeMode
import ua.dazhboh.widget.data.model.WidgetThemeShell
import ua.dazhboh.widget.data.model.WidgetUiState
import ua.dazhboh.widget.data.prefs.AppSettings
import ua.dazhboh.widget.notifications.NotificationHelper
import ua.dazhboh.widget.notifications.TestNotificationStatus
import ua.dazhboh.widget.ui.LocaleHelper
import ua.dazhboh.widget.ui.components.BulbIcon
import ua.dazhboh.widget.ui.components.DashboardCard
import ua.dazhboh.widget.ui.components.DiagnosticLogViewer
import ua.dazhboh.widget.ui.components.ProgressBarWithThumb
import ua.dazhboh.widget.ui.locString
import ua.dazhboh.widget.ui.theme.AccentAmber
import ua.dazhboh.widget.ui.theme.CardBg
import ua.dazhboh.widget.ui.theme.CardBorder
import ua.dazhboh.widget.ui.theme.DazhbohTheme
import ua.dazhboh.widget.ui.theme.InputBg
import ua.dazhboh.widget.ui.theme.InputBorder
import ua.dazhboh.widget.ui.theme.ScreenBg
import ua.dazhboh.widget.ui.theme.ScreenBorder
import ua.dazhboh.widget.ui.theme.TextDark
import ua.dazhboh.widget.ui.theme.TextMuted
import ua.dazhboh.widget.data.stats.HistoryExportHelper
import ua.dazhboh.widget.data.stats.ScheduleHistoryStore
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime

enum class SimScenario(val label: String) {
    POWER_ON("Світло є"),
    POWER_OFF("Світла немає"),
    EMERGENCY("Екстрені"),
    NO_SCHEDULE("Немає графіка"),
    END_OF_DAY_SAME_TOMORROW("Кінець доби (завтра ON)"),
    TOMORROW_NOT_PUBLISHED("Завтра не сформовано"),
    NOT_CONFIGURED("Перший запуск"),
    FORMAT_CHANGED("Змінено формат")
}

private data class ChangelogRelease(
    val version: String,
    val tag: String?,
    val bullets: List<String>
)

private val changelogReleasesUk = listOf(
    ChangelogRelease(
        version = "v1.2.5",
        tag = null,
        bullets = listOf(
            "Додано компактний індикатор «↑/↓» порівняння середньої тривалості відключень із попереднім тижнем/місяцем у спойлері «Статистика» (Тиждень/Місяць), що показується лише коли є історія порівняння та різниця не дорівнює нулю.",
            "Прибрано верхній бейдж «Сер. …» над графіками Тиждень/Місяць; мінімум/середнє/максимум залишилися в картці підсумків.",
            "Додано експорт історії графіків у JSON через системний вибір файлу («Експорт історії» в розділі «Журнал діагностики») з копіюванням до буфера як резервним шляхом та коротким статусом успіху/помилки.",
            "Не рисувати фіктивні стовпці/маркери для днів без збережених знімків, щоб показник охоплення був чесним."
        )
    ),
    ChangelogRelease(
        version = "v1.2.4",
        tag = null,
        bullets = listOf(
            "ОТА-оновлення до версії 1.2.4 (build 25)."
        )
    ),
    ChangelogRelease(
        version = "v1.2.3",
        tag = null,
        bullets = listOf(
            "Перенесено показ тривалості «Без світла» в один рядок поруч із «Сьогодні» та «Завтра» на головній картці й віджеті 4×3 (включно з «0 год», коли завтра відключень немає), залишивши нижній рядок «Оновлено о …» чистим.",
            "Центровано рядок метаданих «Оновлено о … · YASNO» на картці застосунку.",
            "Додано індикатор зміни графіка у статистиці дня (зелений ↑ / червоний ↓), коли тривалість світла змінилася.",
            "Додано у футері головного екрана час останнього оновлення графіка на джерелі («Графік оновлено: …»).",
            "Забезпечено точну синхронізацію всіх чисел, підсумків, мінімумів/середніх/максимумів і вибору стовпців у спойлері «Статистика» при перемиканні періодів (День / Тиждень / Місяць), гортанні сторінок та оновленні історії графіків.",
            "Виправлено обробку та форматування порожніх і пропущених дат у статистиці: чистий формат dd.MM без зламаних закінчень, чітке розрізнення днів без відключень і незаписаних дат та обмеження меж календарних періодів."
        )
    ),
    ChangelogRelease(
        version = "v1.2.2",
        tag = null,
        bullets = listOf(
            "У режимі «День» спойлера «Статистика» додано фірмову спливаючу підказку при натисканні на сегмент (як на 24-годинній шкалі головного віджета: статус «Зі світлом» / «Без світла», часовий інтервал та точна тривалість).",
            "Нижня картка «Дня» стала статичним оглядом доби: кількість відключень, загальний час без світла й зі світлом, найкоротше/середнє/найдовше відключення та індикатор зафіксованих змін графіка за цей день.",
            "У режимах «Тиждень» та «Місяць» кожен день відображається парою пропорційних стовпців поруч — зелений (зі світлом) і червоний (без світла), причому в «Місяці» стовпці й відступи автоматично стають тоншими та компактнішими для чистого перегляду всього місяця."
        )
    ),
    ChangelogRelease(
        version = "v1.2.1",
        tag = null,
        bullets = listOf(
            "Оновлено режими «День / Тиждень / Місяць» у спойлері «Статистика»: у «Дні» шкала показує зелений і червоний баланс з карткою деталей дня, а в «Тижні» та «Місяці» — чистий червоний індикатор часу без світла та повне зведення періоду.",
            "Додано плавну горизонтальну навігацію свайпами (та стрілками) по днях, тижнях і місяцях зі збереженням клікабельності стовпців графіка та без конфліктів із вертикальним прокручуванням.",
            "Очищено оформлення «Статистики»: прибрано зелену галочку із заголовка спойлера (залишився лише шеврон) та напівпрозорий зовнішній ореол навколо вибраного стовпця."
        )
    ),
    ChangelogRelease(
        version = "v1.2.0",
        tag = null,
        bullets = listOf(
            "Додано інтерактивний спойлер «Статистика» на основі локальної збереженої історії графіків (без жодної аналітики чи передачі даних).",
            "Реалізовано плавний перемикач періодів (День / Тиждень / Місяць), шкалу співвідношення часу зі світлом та без нього, мінімальну/середню/максимальну тривалість вікна відключень та аналіз за днями тижня й числами місяця.",
            "Додано інтерактивну стовпчикову діаграму з плавним морфінгом висоти стовпців і пунктирної лінії середнього: натискання на будь-який стовпець відкриває точні інтервали відключень (HH:mm–HH:mm) і підсумки за цей період."
        )
    ),
    ChangelogRelease(
        version = "v1.1.9",
        tag = null,
        bullets = listOf(
            "Оновлено кнопку перевірки оновлень у футері: прозорий фон у тон екрана, мінімалістична зелена векторна галочка (як у заголовках спойлерів) та чистий підпис «Остання версія додатку» без емодзі.",
            "Оптимізовано плавність інтерфейсу та рендерингу: ізольовано анімацію кнопки «Оновити» у графічному шарі, прибрано конфлікт анімацій у спойлерах налаштувань, перенесено зсув маркерів шкали на фазу розміщення та усунено зайві повторні оновлення стану."
        )
    ),
    ChangelogRelease(
        version = "v1.1.8",
        tag = null,
        bullets = listOf(
            "Оновлено футер налаштувань: час оновлення даних перенесено над тонким роздільником, а кнопка перевірки оновлень стала компактною (за шириною тексту) із плавною анімацією переходу станів та діалогу.",
            "Оновлено підписи й іконки кнопки оновлення: «Остання версія додатку ✔️» для актуальної версії та «Доступне оновлення додатку» з векторною іконкою синхронізації за наявності релізу.",
            "У «Лабораторії» додано перший розгорнутий за замовчуванням розділ «Про застосунок» із логотипом Дажбога, описом та кнопками LinkedIn і GitHub у фірмовій палітрі."
        )
    ),
    ChangelogRelease(
        version = "v1.1.7",
        tag = null,
        bullets = listOf(
            "Поміняно місцями кнопки панелі дій: «Скинути» тепер ліворуч, а «Зберегти» — праворуч.",
            "Додано кнопку перевірки та встановлення оновлень із GitHub у кінці налаштувань з автоматичною перевіркою при відкритті додатка за наявності інтернету (контурна, коли оновлень немає, та помаранчева — коли доступна нова версія)."
        )
    ),
    ChangelogRelease(
        version = "v1.1.6",
        tag = null,
        bullets = listOf(
            "Повернуто всі регіони України (включно з Дніпропетровською та Київською областями й м. Київ) до списку ручного вибору регіону.",
            "Додано нейтральний початковий стан «— Обрати регіон —» при першому запуску — вибір черги з’являється лише після вибору регіону або визначення адреси.",
            "Реалізовано автоматичну синхронізацію між підбором за адресою та ручним блоком: визначена адреса (наприклад, Кривий Ріг, група 8.1) одразу підставляє відповідний регіон, перелік груп (1.1–18.1 / 1.1–60.1 / 1.1–6.2) та підсвічує активну групу."
        )
    ),
    ChangelogRelease(
        version = "v1.1.5",
        tag = null,
        bullets = listOf(
            "Перебудовано розділ «Регіон і черга»: підбір черги за адресою винесено на початок без дубльованого вибору регіону — регіон і ОСР визначаються автоматично за населеним пунктом.",
            "Ручний вибір регіону та черги (1.1–6.2) перенесено у вторинний розгортуваний блок нижче із типовим регіоном за замовчуванням (Львівська область), щоб не дублювати Київ та Дніпропетровщину.",
            "Оновлено картку підтвердження визначеної адреси: світла спокійна поверхня із зеленою галочкою та чистим підписом «Група X.Y · За адресою: <ОСР>, Yasno»."
        )
    ),
    ChangelogRelease(
        version = "v1.1.4",
        tag = null,
        bullets = listOf(
            "«Тихі сповіщення» під час режиму «Не турбувати» вимкнено за замовчуванням — без ручного ввімкнення сповіщення у цей час повністю приглушуються.",
            "Оновлено кольори шкали прогресу, бігунка й маркера на темно-синій картці в застосунку, щоб вони гармонійно відповідали синій палітрі замість жовтого акценту.",
            "Адаптовано кнопку «Оновити» на темно-синьому віджеті під синю палітру та виправлено квадратну сіру анімацію натискання — ефект торкання тепер чітко обрізаний по округлій формі кнопки."
        )
    ),
    ChangelogRelease(
        version = "v1.1.3",
        tag = null,
        bullets = listOf(
            "Прибрано статичну кнопку «Зберегти» внизу списку, коли змін немає — панель «Зберегти» / «Скинути» з’являється лише як плаваюча за наявності незбережених змін.",
            "Налаштовано збалансований розмір лампочки на віджеті 2×2 (32–36 dp) та покращено відступи від країв і між блоками для вільнішого читання.",
            "Виправлено перекриття значка попередження (!) і капсули статусу на віджеті 2×2 та інших розмірах."
        )
    ),
    ChangelogRelease(
        version = "v1.1.2",
        tag = null,
        bullets = listOf(
            "Значно збільшено лампочку стану на домашніх віджетах (у 2.5–2.8 раза на 2×2 та пропорційно на 4×2 і 4×3) зі збереженням чітких підписів, шкали прогресу й часу оновлення без обрізань.",
            "Спрощено підбір черги за адресою: кроки вибору населеного пункту, вулиці й будинку зберігаються автоматично, визначена група застосовується миттєво з автоматичним перемиканням джерела на YASNO, а картка підтвердження отримала теплий жовтий акцент з індикатором-приміткою (!).",
            "Панель «Зберегти» / «Скинути» тепер плавно спливає знизу поверх розділів за наявності незбережених змін і повертається в кінець списку після збереження.",
            "Виправлено розміщення лічильника «Записів: N» у журналі діагностики та оновлено текст вікна «Дані» з YASNO як основним джерелом."
        )
    ),
    ChangelogRelease(
        version = "v1.1.1",
        tag = null,
        bullets = listOf(
            "Розширено розділ «Мова» до «Мови і теми» з вибором персоналізованої теми віджета: Динамічна, Сіра, Жовта, Синя або Системна (світла — жовта, темна — синя) та миттєвим попереднім переглядом на головній картці.",
            "Уніфіковано відображення лампочки стану та зеленого/червоного індикатора («Світло є» / «Світла немає») на віджетах 2×2, 4×2, 4×3 і головній картці з чітким контрастом тексту, капсул і шкали прогресу для кожної теми."
        )
    ),
    ChangelogRelease(
        version = "v1.1.0",
        tag = null,
        bullets = listOf(
            "Перенесено журнал діагностики виключно в «Лабораторію» — футер головного екрана повернуто до чистого вигляду («Дані · Версія 1.1.0 · Де світло?»).",
            "Замінено підказку поля вулиці в підборі за адресою на нейтральну («Введіть назву вулиці»).",
            "Оптимізовано фонову роботу та стабільність: запис журналу діагностики перенесено в асинхронний фоновий потік без блокування інтерфейсу, прибрано зайві повторні читання DataStore, а ручне оновлення й режим «Кеш» коректно працюють в офлайні з урахуванням черги, визначеної за адресою."
        )
    ),
    ChangelogRelease(
        version = "v1.0.9",
        tag = null,
        bullets = listOf(
            "Додано підбір черги за адресою через публічний API YASNO («Підібрати чергу за адресою» у розділі «Регіон і черга»): вибір населеного пункту, вулиці та будинку автоматично визначає точну групу ОСР (наприклад, 7.1 або 8.1) і застосовує її до всіх джерел, зберігаючи звичну чергу (1.1–6.2) на картці й віджетах.",
            "Посилено автоматичний ланцюг джерел (YASNO → UA Monitor → Резерв → Кеш): якщо джерело повертає відсутню чергу або порожні інтервали (навіть із прапором emergency), застосунок пише WARN у журнал і переходить до наступного живого джерела.",
            "Додано захист локального кешу: порожня відповідь без інтервалів більше ніколи не перезаписує наявний валідний кешований графік."
        )
    ),
    ChangelogRelease(
        version = "v1.0.8",
        tag = null,
        bullets = listOf(
            "Додано журнал діагностики подій і помилок (до 200 записів зі збереженням між оновленнями) із фіксацією спроб джерел, HTTP-помилок, відсутніх черг, пропусків preset і переходів на резерв або кеш.",
            "Додано швидкий перегляд журналу в «Лабораторії» та за кнопкою «Лог» у футері головного екрана з кольоровими рівнями (INFO, WARN, ERROR), копіюванням в один дотик («Скопіювати лог») та очищенням."
        )
    ),
    ChangelogRelease(
        version = "v1.0.7",
        tag = null,
        bullets = listOf(
            "Додано розгортуваний розділ «Джерело даних» у налаштуваннях із вибором режиму: Автоматично, UA Monitor, YASNO, Резерв (mrkaktuz) або Кеш (офлайн без мережевих запитів) та показом активного джерела на картці.",
            "Повернуто класичний перелік черг 1.1–6.2 для Дніпропетровської області та м. Дніпро (ДнЕМ) без зайвих черг 7.1–18.1.",
            "Прибрано підстановку тижневих шаблонів (preset) у mrkaktuz: якщо фактичні інтервали (fact) відсутні, автоматичний ланцюг одразу переходить до UA Monitor або локального кешу.",
            "Виправлено обрізання тексту на компактному віджеті 2×2: плашка «Світла немає» вміщується повністю в один рядок, а підпис «Оновлено о HH:mm» не обрізається знизу."
        )
    ),
    ChangelogRelease(
        version = "v1.0.6",
        tag = null,
        bullets = listOf(
            "Прибрано приховану підміну ОСР у YASNO API v2 (ДТЕК ДнЕМ 301 → ЦЕК 303): якщо черга відсутня в основному ОСР користувача, ланцюг одразу переходить до резервного джерела mrkaktuz або локального кешу без показу графіка іншого оператора.",
            "Додано підтримку нових 18 груп ДТЕК ДнЕМ (7.1–18.1) у виборі черги для Дніпропетровської області та м. Дніпро (ДнЕМ).",
            "Виправлено відображення віджета 2×2: додано компактний макет для станів без графіка/екстрених відключень із повною капсулою статусу, текстом стану, необрізаним часом оновлення та компактною кнопкою оновлення."
        )
    ),
    ChangelogRelease(
        version = "v1.0.5",
        tag = null,
        bullets = listOf(
            "Виправлено визначення регіону та ОСР у YASNO API v2 для Дніпропетровської області (ДТЕК ДнЕМ як основний ОСР та автоматична перевірка ЦЕК, якщо черга відсутня в основному ОСР).",
            "Збережено інтервали графіка при статусі EmergencyShutdowns у YASNO: під час екстрених відключень картка та віджети показують банер екстрених відключень разом із відомими інтервалами «Зараз» / «Далі» та 24-годинною шкалою.",
            "Виправлено парсинг резервного джерела mrkaktuz/outages-data для черг із префіксом GPV та для черг, у яких на сьогодні доступні лише інтервали preset (зокрема ДТЕК ДнЕМ черга 4.2)."
        )
    ),
    ChangelogRelease(
        version = "v1.0.4",
        tag = null,
        bullets = listOf(
            "Додано надійний ланцюг резервних джерел (Fallback Chain): основний запит через YASNO API v2 із кешуванням каталогу регіонів на 24 год, автоматичний перехід на резервне джерело (mrkaktuz/outages-data) при недоступності або непідтримуваному регіоні та локальний кеш в офлайні.",
            "Додано явну обробку статусів YASNO v2 (ScheduleApplies, WaitingForSchedule, EmergencyShutdowns) і жорсткі таймаути запитів (5–7 с) без зайвих HTTP-викликів для регіонів поза покриттям YASNO.",
            "На картці головного екрана поруч із часом оновлення відображається активне джерело даних («• YASNO», «• Резерв» або «• Кеш»)."
        )
    ),
    ChangelogRelease(
        version = "v1.0.3",
        tag = null,
        bullets = listOf(
            "Додано лічильник загальної тривалості відключень за сьогодні на головному екрані («Без світла: … год», приховується, якщо відключень немає).",
            "Приховано рядок «Завтра: …» на головному екрані та у віджеті 4×3, доки графік на завтра не сформований.",
            "Уніфіковано підпис «Зараз» на всіх віджетах (2×2, 4×2, 4×3), вирівняно блоки «Зараз» і «Далі» та перенесено час оновлення у правий нижній кут у віджеті 4×2.",
            "Виправлено закруглення країв шкали прогресу на всіх домашніх віджетах (1:1 під фактичну ширину).",
            "Оновлено назви розділів («Регіон і черга», «Тихі сповіщення», «Лабораторія») та українську локалізацію в «Лабораторії»."
        )
    ),
    ChangelogRelease(
        version = "v1.0.2",
        tag = null,
        bullets = listOf(
            "Покращено пропорції 24-годинних шкал (сьогодні й завтра) у віджеті 4×3: чіткі округлі сегменти висотою 14dp без горизонтального розтягування.",
            "Збільшено шрифт поточного й наступного інтервалів та рівномірно розподілено вертикальні відступи у віджеті 4×3 без порожнього проміжку посередині."
        )
    ),
    ChangelogRelease(
        version = "v1.0.1",
        tag = null,
        bullets = listOf(
            "Додано другу 24-годинну шкалу на завтра на головному екрані та у віджеті 4×3 (показується лише коли графік на завтра сформований).",
            "Інтерактивні сегменти на шкалі завтрашнього дня: торкання відкриває підказку з інтервалом та тривалістю.",
            "Покращено вісь шкали сьогоднішнього дня: мітки 00 та 24 плавно приховуються, коли їх перекриває плашка поточного часу."
        )
    ),
    ChangelogRelease(
        version = "v1.0.0",
        tag = "Реліз",
        bullets = listOf(
            "Віджети 2×2, 4×2 та 4×3 із підтримкою масштабування та інтерактивною 24-годинною шкалою в застосунку.",
            "Миттєвий перегляд будь-якого регіону й черги без перезапису збережених налаштувань.",
            "Надійні фонові оновлення, сповіщення про зміну графіка, точні нагадування та тихий режим «Не турбувати».",
            "Оптимізована релізна збірка з плавними анімаціями та компактним інтерфейсом."
        )
    )
)

private val changelogReleasesEn = listOf(
    ChangelogRelease(
        version = "v1.2.5",
        tag = null,
        bullets = listOf(
            "Added a compact ↑/↓ outage-average trend vs the previous week/month in the Statistics spoiler (Week/Month), shown only when comparison history exists and the delta is non-zero.",
            "Removed the top Avg badge above Week/Month charts; Min/Avg/Max remain in the summary card.",
            "Added history JSON export via the system document picker from the Diagnostic log card, with clipboard copy fallback and a brief success/failure status.",
            "Do not draw placeholder bars/markers for days without saved snapshots so coverage stays honest."
        )
    ),
    ChangelogRelease(
        version = "v1.2.4",
        tag = null,
        bullets = listOf(
            "OTA release build v1.2.4 (build 25)."
        )
    ),
    ChangelogRelease(
        version = "v1.2.3",
        tag = null,
        bullets = listOf(
            "Placed total outage hours inline beside Today and Tomorrow rows on the 4×3 widget and dashboard preview (including 0h when tomorrow has no outages), keeping the bottom \"Updated at\" row clean.",
            "Ensured reliable synchronization of all totals, min/avg/max metrics, and bar selections in the Statistics spoiler across Day / Week / Month switches, page swipes, and schedule history updates.",
            "Fixed empty and missing date handling in Statistics: clean dd.MM formatting without broken ordinal suffixes, distinct rendering for zero-outage vs unrecorded dates, and clamped calendar period bounds."
        )
    ),
    ChangelogRelease(
        version = "v1.2.2",
        tag = null,
        bullets = listOf(
            "Added a main-widget-style floating callout popover when tapping segments in Statistics Day mode, showing power status (Power on / Power off), exact time range, and formatted duration.",
            "Made the Day bottom summary card static for the selected day, displaying total outages count, time without/with power, shortest/average/longest outage duration, and logged schedule changes for that day.",
            "Upgraded Week and Month charts to display paired side-by-side green (power on) and red (power off) bars per day, automatically switching to slim compact bars and milestone day ticks across the full Month view."
        )
    ),
    ChangelogRelease(
        version = "v1.2.1",
        tag = null,
        bullets = listOf(
            "Unified Day / Week / Month modes in the Statistics spoiler: Day mode shows the green/red power balance and day details card, while Week and Month modes show a clean red outage-only indicator and full period summaries.",
            "Added smooth horizontal swipe (and arrow) navigation across days, weeks, and months while keeping bar taps responsive and conflict-free with vertical scrolling.",
            "Cleaned up Statistics styling by removing the green checkmark from the Statistics spoiler header (chevron only) and removing the translucent outer halo around selected chart bars."
        )
    ),
    ChangelogRelease(
        version = "v1.2.0",
        tag = null,
        bullets = listOf(
            "Added an interactive \"Statistics\" spoiler powered 100% by locally persisted daily schedule snapshots (no analytics SDKs or telemetry).",
            "Added a fluid sliding Day / Week / Month period selector, morphing power-on vs power-off ratio bar, min/avg/max outage window breakdown, and weekday & day-of-month pattern insights.",
            "Built an interactive clickable bar chart with animated bar heights and dashed average line: tapping any bar smoothly transitions the detail card showing exact outage intervals (HH:mm–HH:mm) and totals."
        )
    ),
    ChangelogRelease(
        version = "v1.1.9",
        tag = null,
        bullets = listOf(
            "Refined the footer update pill when up to date: transparent background matching the screen, minimalist green vector checkmark matching Settings spoiler headers, and clean emoji-free \"Latest app version\" label.",
            "Improved UI smoothness and performance: isolated the Refresh icon spin in its own graphics layer, removed competing accordion height animations, moved timeline/progress marker offsets to placement phase, and deduplicated redundant state and update-check emissions."
        )
    ),
    ChangelogRelease(
        version = "v1.1.8",
        tag = null,
        bullets = listOf(
            "Redesigned the Settings footer: moved the last-updated timestamp above a thin divider, made the GitHub update pill compact (wrap-content width), and added smooth morph and modal animations.",
            "Refined update button labels and icons: \"Latest app version ✔️\" when up to date and \"App update available\" with a crisp circular sync vector icon when a new release is ready.",
            "Added an expanded-by-default \"About app\" card at the top of Labs featuring the Dazhboh logo, app overview, and themed LinkedIn and GitHub pill buttons."
        )
    ),
    ChangelogRelease(
        version = "v1.1.7",
        tag = null,
        bullets = listOf(
            "Swapped the Save/Reset action bar buttons so \"Reset\" is on the left and \"Save\" is on the right.",
            "Added a GitHub Releases update button at the bottom of Settings with automatic check on app launch when online (outlined like Reset when up to date, solid orange like Save when an update is available, with direct APK download and install)."
        )
    ),
    ChangelogRelease(
        version = "v1.1.6",
        tag = null,
        bullets = listOf(
            "Restored all Ukrainian regions (including Dnipropetrovsk Region, Kyiv Region, and Kyiv) to the manual region dropdown.",
            "Added a neutral \"— Select region —\" placeholder on fresh first launch, keeping queue selection hidden until a region is chosen or an address is resolved.",
            "Automatically synced address-lookup results into the manual region & queue section so resolving an address (e.g. Kryvyi Rih, group 8.1) selects the matched region, shows its group set (1.1–18.1 / 1.1–60.1 / 1.1–6.2), and highlights the active group."
        )
    ),
    ChangelogRelease(
        version = "v1.1.5",
        tag = null,
        bullets = listOf(
            "Restructured the \"Region & Queue\" card so address-based lookup comes first without a duplicate region dropdown — Yasno lookup now resolves the region and DSO automatically from the settlement.",
            "Moved manual region and queue (1.1–6.2) selection into a secondary collapsible section below, defaulting to a standard fixed-queue region (Lviv Region) without duplicating Kyiv/Dnipropetrovsk.",
            "Replaced the amber warning confirmation card with a calm light status surface featuring a green checkmark and clean wording (\"Group X.Y · By address: <DSO>, Yasno\")."
        )
    ),
    ChangelogRelease(
        version = "v1.1.4",
        tag = null,
        bullets = listOf(
            "Quiet notifications during Do Not Disturb are now off by default, suppressing alerts during the DND window unless explicitly enabled.",
            "Matched the progress bar fill, track, thumb, and timeline marker on the dark-blue in-app dashboard card to the cool blue palette instead of yellow.",
            "Styled the Refresh button on the dark-blue widget to harmonize with the blue theme and fixed the rectangular press ripple so touch feedback stays cleanly clipped inside the rounded pill."
        )
    ),
    ChangelogRelease(
        version = "v1.1.3",
        tag = null,
        bullets = listOf(
            "Removed the static bottom Save bar when there are no pending edits, keeping only the floating Save / Reset bar when unsaved changes exist.",
            "Tuned the 2×2 widget bulb to a balanced middle size (32–36 dp) and improved outer/vertical padding so labels have clean breathing room.",
            "Fixed overlap between the warning (!) triangle icon and the status badge across 2×2 and larger widgets."
        )
    ),
    ChangelogRelease(
        version = "v1.1.2",
        tag = null,
        bullets = listOf(
            "Significantly enlarged the state light-bulb graphic across home-screen widgets (2.5–2.8× larger on 2×2 and proportionally larger on 4×2 and 4×3) while keeping status badges, intervals, progress bars, and update timestamps completely unclipped.",
            "Streamlined address-based queue lookup: city, street, and house progress saves step-by-step, the resolved group applies immediately while automatically switching the data source to YASNO, and the confirmation card uses a warm yellow accent with a compact notice triangle (!).",
            "Made the Save / Reset action bar float cleanly at the bottom of the screen above the settings spoilers whenever there are unsaved changes, returning to the normal scroll flow when clean.",
            "Fixed the \"Entries: N\" counter fit in the diagnostic log viewer and updated the \"Data\" modal copy to highlight YASNO as the primary source."
        )
    ),
    ChangelogRelease(
        version = "v1.1.1",
        tag = null,
        bullets = listOf(
            "Expanded the \"Language\" section into \"Languages & themes\" with 5 selectable widget themes — Dynamic, Gray, Yellow, Blue, and System (light renders yellow, dark renders blue) — with live dashboard preview.",
            "Unified the state bulb icon and green/red status indicator (\"Power ON\" / \"Power OFF\") across 2×2, 4×2, and 4×3 widgets and the dashboard card with crisp contrast on every theme shell."
        )
    ),
    ChangelogRelease(
        version = "v1.1.0",
        tag = null,
        bullets = listOf(
            "Moved the diagnostic log viewer exclusively inside Labs and restored the clean main footer (\"Data · Version 1.1.0 · Where's the light?\").",
            "Replaced the specific street example in address lookup with a clean generic prompt (\"Enter street name\").",
            "Completed full architecture audit and optimizations: moved DiagnosticLogStore persistence to a non-blocking coalesced background I/O thread, removed redundant DataStore reads in alarms/receivers, and fixed offline/Cache-only refresh scheduling with full resolvedFeedQueue consistency."
        )
    ),
    ChangelogRelease(
        version = "v1.0.9",
        tag = null,
        bullets = listOf(
            "Added inline Yasno address-based queue lookup (\"Find queue by address\" in Region & Queue): pick city, street, and house to resolve the exact DSO group (e.g., 7.1 or 8.1) and route all live sources through it while keeping the clean 1.1–6.2 display queue on the dashboard and widgets.",
            "Hardened Automatic multi-source failover (YASNO → UA Monitor → Backup → Local Cache): missing queues or empty today+tomorrow intervals (even with an emergency flag) now log a WARN and cleanly fail over to the next live source.",
            "Protected local cache against overwrites: empty responses without intervals can never overwrite an existing valid cached schedule."
        )
    ),
    ChangelogRelease(
        version = "v1.0.8",
        tag = null,
        bullets = listOf(
            "Added a persisted diagnostic event & error log (up to 200 entries) capturing data source attempts, HTTP/network errors, unmatched queues, skipped presets, and fallback transitions.",
            "Added a scrollable color-coded log viewer with one-tap \"Copy log\" and \"Clear\" actions, accessible both from the footer \"Log\" link and inside Labs."
        )
    ),
    ChangelogRelease(
        version = "v1.0.7",
        tag = null,
        bullets = listOf(
            "Added an expandable \"Data source\" settings section supporting Automatic, UA Monitor, YASNO, Backup (mrkaktuz), and offline Cache-only modes with the active source shown on the dashboard card.",
            "Restored the classic 1.1–6.2 queue grid for Dnipropetrovsk Region and Dnipro City (DNEM).",
            "Stopped serving generic weekly preset templates from mrkaktuz when fact intervals are missing so Automatic mode cleanly queries UA Monitor before falling back to local cache.",
            "Fixed text clipping on the compact 2×2 widget so the \"Power OFF\" status badge fits cleanly on one line and the bottom \"Updated at HH:mm\" timestamp stays inside the card."
        )
    ),
    ChangelogRelease(
        version = "v1.0.6",
        tag = null,
        bullets = listOf(
            "Removed silent cross-DSO substitution in YASNO API v2 (DTEK DNEM 301 → CEK 303): when a queue is absent from the user's primary DSO, the fallback chain now moves cleanly to mrkaktuz backup or local cache instead of serving another operator's schedule.",
            "Added DTEK DNEM's 18-group queue options (7.1–18.1) for Dnipropetrovsk Region and Dnipro City (DNEM).",
            "Fixed 2×2 home-screen widget rendering with a dedicated compact no-data/emergency layout featuring an unclipped status capsule, clear status body, full update timestamp, and compact icon-only refresh action."
        )
    ),
    ChangelogRelease(
        version = "v1.0.5",
        tag = null,
        bullets = listOf(
            "Fixed YASNO API v2 region and DSO resolution for Dnipropetrovsk Region (defaulting to primary DSO DTEK DNEM and checking secondary CEK when a queue key is absent from the primary DSO).",
            "Preserved schedule intervals returned alongside YASNO EmergencyShutdowns so the dashboard and widgets show the emergency banner while still displaying known Now/Next intervals and the 24-hour timeline.",
            "Improved mrkaktuz/outages-data backup parsing with GPV queue key normalization and same-day preset fallback when fact intervals are unavailable for a queue (such as DTEK DNEM queue 4.2)."
        )
    ),
    ChangelogRelease(
        version = "v1.0.4",
        tag = null,
        bullets = listOf(
            "Added a reliable Fallback Chain for outage schedules: primary YASNO API v2 with 24h region/DSO catalog caching, seamless fallback to GitHub backup data (mrkaktuz/outages-data) when unavailable or unsupported, and local cache fallback when offline.",
            "Added explicit YASNO v2 status handling (ScheduleApplies, WaitingForSchedule, EmergencyShutdowns) and strict per-request timeouts (5–7s) with a zero-request region coverage guard.",
            "Displayed a compact active data source hint beside the update timestamp on the main dashboard card (\"• YASNO\", \"• Backup\", or \"• Cache\")."
        )
    ),
    ChangelogRelease(
        version = "v1.0.3",
        tag = null,
        bullets = listOf(
            "Added today's total scheduled outage duration counter on the main dashboard (hidden when there are no outages).",
            "Hid the unformed tomorrow text line on the main dashboard and 4×3 widget until tomorrow's schedule is published.",
            "Unified the \"Now\" label across 2×2, 4×2, and 4×3 widgets, aligned the 4×2 interval columns, placed emergency warning above the bar, and right-aligned the 4×2 update timestamp.",
            "Fixed progress bar semicircular end-cap rounding on home-screen widgets using exact rendered inner width.",
            "Renamed sections to \"Region & Queue\", \"Silent notifications\", and \"Labs\" and polished Ukrainian localization in Labs."
        )
    ),
    ChangelogRelease(
        version = "v1.0.2",
        tag = null,
        bullets = listOf(
            "Refined today and tomorrow 24-hour timeline bars in the 4×3 widget with crisp 14dp rounded pills and strict 1:1 semicircular caps.",
            "Enlarged current and next interval hours and evenly balanced vertical spacing across the 4×3 widget with no middle gap."
        )
    ),
    ChangelogRelease(
        version = "v1.0.1",
        tag = null,
        bullets = listOf(
            "Added a conditional second 24-hour timeline bar for tomorrow on the main dashboard and 4×3 widget whenever tomorrow's schedule is formed.",
            "Interactive tomorrow timeline pills: tapping any segment opens a tooltip with its status, interval, and duration.",
            "Polished today's timeline axis so 00 and 24 tick labels fade smoothly when overlapped by the current-time pill."
        )
    ),
    ChangelogRelease(
        version = "v1.0.0",
        tag = "Release",
        bullets = listOf(
            "Responsive 2×2, 4×2, and 4×3 home-screen widgets plus an interactive 24-hour timeline in the app.",
            "Instant live preview of any region and queue without overwriting saved settings.",
            "Reliable background sync, schedule change alerts, exact pre-outage reminders, and silent Do Not Disturb mode.",
            "Optimized release build with smooth animations and a compact interface."
        )
    )
)

object MockScheduleFactory {
    fun getSchedule(
        scenario: SimScenario,
        themeMode: WidgetThemeMode = WidgetThemeMode.DYNAMIC,
        isSystemDark: Boolean = false
    ): Pair<WidgetUiState, Instant> {
        val today = LocalDate.of(2026, 11, 20)
        val tomorrow = LocalDate.of(2026, 11, 21)

        val slotsToday = mutableMapOf<LocalTime, PowerState>()
        val slotsTomorrow = mutableMapOf<LocalTime, PowerState>()

        for (i in 0 until 48) {
            val h = i / 2
            val m = if (i % 2 == 0) 0 else 30
            val time = LocalTime.of(h, m)
            slotsToday[time] = PowerState.ON
            slotsTomorrow[time] = PowerState.ON
        }

        return when (scenario) {
            SimScenario.POWER_ON -> {
                for (i in 0..11) slotsToday[LocalTime.of(i / 2, if (i % 2 == 0) 0 else 30)] = PowerState.OFF
                for (i in 25..32) slotsToday[LocalTime.of(i / 2, if (i % 2 == 0) 0 else 30)] = PowerState.OFF
                val bundle = ScheduleBundle(DaySchedule(today, slotsToday), DaySchedule(tomorrow, slotsTomorrow))
                val now = ZonedDateTime.of(2026, 11, 20, 10, 30, 0, 0, TimeUtils.KYIV_ZONE).toInstant()
                UiStateMapper.mapToUiState(bundle, emergency = false, now = now, queueName = "4.2", themeMode = themeMode, isSystemDark = isSystemDark) to now
            }
            SimScenario.POWER_OFF -> {
                for (i in 25..32) slotsToday[LocalTime.of(i / 2, if (i % 2 == 0) 0 else 30)] = PowerState.OFF
                // Multi-segment tomorrow schedule (00:00–01:30 OFF, 08:00–15:30 OFF) for testing 2-bar view
                for (i in 0..2) slotsTomorrow[LocalTime.of(i / 2, if (i % 2 == 0) 0 else 30)] = PowerState.OFF
                for (i in 16..30) slotsTomorrow[LocalTime.of(i / 2, if (i % 2 == 0) 0 else 30)] = PowerState.OFF
                val bundle = ScheduleBundle(DaySchedule(today, slotsToday), DaySchedule(tomorrow, slotsTomorrow))
                val now = ZonedDateTime.of(2026, 11, 20, 15, 43, 0, 0, TimeUtils.KYIV_ZONE).toInstant()
                UiStateMapper.mapToUiState(bundle, emergency = false, now = now, queueName = "4.2", themeMode = themeMode, isSystemDark = isSystemDark) to now
            }
            SimScenario.EMERGENCY -> {
                for (i in 25..32) slotsToday[LocalTime.of(i / 2, if (i % 2 == 0) 0 else 30)] = PowerState.OFF
                val bundle = ScheduleBundle(DaySchedule(today, slotsToday), null, isEmergency = true)
                val now = ZonedDateTime.of(2026, 11, 20, 15, 43, 0, 0, TimeUtils.KYIV_ZONE).toInstant()
                UiStateMapper.mapToUiState(bundle, emergency = true, now = now, queueName = "4.2", themeMode = themeMode, isSystemDark = isSystemDark) to now
            }
            SimScenario.NO_SCHEDULE -> {
                val now = ZonedDateTime.of(2026, 11, 20, 12, 0, 0, 0, TimeUtils.KYIV_ZONE).toInstant()
                UiStateMapper.mapToUiState(null, emergency = false, now = now, isConfigured = true, themeMode = themeMode, isSystemDark = isSystemDark) to now
            }
            SimScenario.END_OF_DAY_SAME_TOMORROW -> {
                for (i in 0..46) slotsToday[LocalTime.of(i / 2, if (i % 2 == 0) 0 else 30)] = PowerState.OFF
                val bundle = ScheduleBundle(DaySchedule(today, slotsToday), DaySchedule(tomorrow, slotsTomorrow))
                val now = ZonedDateTime.of(2026, 11, 20, 23, 54, 0, 0, TimeUtils.KYIV_ZONE).toInstant()
                UiStateMapper.mapToUiState(bundle, emergency = false, now = now, queueName = "4.2", themeMode = themeMode, isSystemDark = isSystemDark) to now
            }
            SimScenario.TOMORROW_NOT_PUBLISHED -> {
                for (i in 0..32) slotsToday[LocalTime.of(i / 2, if (i % 2 == 0) 0 else 30)] = PowerState.OFF
                val bundle = ScheduleBundle(DaySchedule(today, slotsToday), null)
                val now = ZonedDateTime.of(2026, 11, 20, 18, 10, 0, 0, TimeUtils.KYIV_ZONE).toInstant()
                UiStateMapper.mapToUiState(bundle, emergency = false, now = now, queueName = "4.2", themeMode = themeMode, isSystemDark = isSystemDark) to now
            }
            SimScenario.NOT_CONFIGURED -> {
                val now = ZonedDateTime.of(2026, 11, 20, 12, 0, 0, 0, TimeUtils.KYIV_ZONE).toInstant()
                UiStateMapper.mapToUiState(null, emergency = false, now = now, isConfigured = false, themeMode = themeMode, isSystemDark = isSystemDark) to now
            }
            SimScenario.FORMAT_CHANGED -> {
                val now = ZonedDateTime.of(2026, 11, 20, 12, 0, 0, 0, TimeUtils.KYIV_ZONE).toInstant()
                val bundle = ScheduleBundle(null, null, isFormatChanged = true)
                UiStateMapper.mapToUiState(bundle, emergency = false, now = now, isConfigured = true, themeMode = themeMode, isSystemDark = isSystemDark) to now
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DebugSimulationScreen(
    settings: AppSettings = AppSettings(),
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val isSystemDark = isSystemInDarkTheme()
    var currentScenario by remember { mutableStateOf(SimScenario.POWER_ON) }
    var previewThemeMode by remember(settings.widgetThemeMode) { mutableStateOf(settings.resolvedWidgetThemeMode) }
    val (uiState, _) = remember(currentScenario, previewThemeMode, isSystemDark) {
        MockScheduleFactory.getSchedule(currentScenario, previewThemeMode, isSystemDark)
    }

    var aboutExpanded by remember { mutableStateOf(true) }
    var simExpanded by remember { mutableStateOf(false) }
    var diagLogExpanded by remember { mutableStateOf(false) }
    var changelogExpanded by remember { mutableStateOf(false) }
    var testNotifStatus by remember { mutableStateOf<TestNotificationStatus?>(null) }
    var exportMessage by remember { mutableStateOf<String?>(null) }
    var exportMessageColor by remember { mutableStateOf(Color(0xFF14532D)) }

    val openExternalLink: (String) -> Unit = remember(context) {
        { url ->
            runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
            }
        }
    }

    val exportMessages = mapOf(
        R.string.debug_export_history_cancelled to locString(R.string.debug_export_history_cancelled),
        R.string.debug_export_history_empty to locString(R.string.debug_export_history_empty),
        R.string.debug_export_history_saved to locString(R.string.debug_export_history_saved),
        R.string.debug_export_history_copied to locString(R.string.debug_export_history_copied),
        R.string.debug_export_history_failed to locString(R.string.debug_export_history_failed)
    )

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val uri = result.data?.data
        if (uri == null) {
            exportMessage = exportMessages.getValue(R.string.debug_export_history_cancelled)
            exportMessageColor = TextMuted
            return@rememberLauncherForActivityResult
        }
        val snapshots = ScheduleHistoryStore.observeAllSnapshots().value
        val totalSnapshots = snapshots.values.sumOf { it.size }
        if (totalSnapshots == 0) {
            exportMessage = exportMessages.getValue(R.string.debug_export_history_empty)
            exportMessageColor = Color(0xFFB45309)
            return@rememberLauncherForActivityResult
        }
        val payload = HistoryExportHelper.buildHistoryJson(snapshots)
        val ok = HistoryExportHelper.exportToUri(context, uri, payload)
        if (ok) {
            exportMessage = exportMessages.getValue(R.string.debug_export_history_saved)
            exportMessageColor = Color(0xFF14532D)
        } else {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            clipboard?.setPrimaryClip(ClipData.newPlainText("Dazhboh History", payload))
            if (clipboard != null) {
                exportMessage = exportMessages.getValue(R.string.debug_export_history_copied)
                exportMessageColor = Color(0xFFB45309)
            } else {
                exportMessage = exportMessages.getValue(R.string.debug_export_history_failed)
                exportMessageColor = Color(0xFF991B1B)
            }
        }
    }

    LaunchedEffect(exportMessage) {
        if (exportMessage != null) {
            delay(2500L)
            exportMessage = null
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ScreenBg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        // Header: "Дебаг" left, amber pill "Закрити" right
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = locString(R.string.debug_title),
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold,
                color = TextDark
            )
            Button(
                onClick = onClose,
                shape = RoundedCornerShape(22.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = AccentAmber,
                    contentColor = TextDark
                ),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp)
            ) {
                Text(
                    text = locString(R.string.debug_close),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextDark
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Card 0: "Про застосунок" / "About app" (first item, expanded by default)
        DebugAccordionCard(
            title = locString(R.string.debug_about_title),
            subtitle = locString(R.string.debug_about_subtitle),
            expanded = aboutExpanded,
            onToggle = { aboutExpanded = !aboutExpanded }
        ) {
            // App logo + title + version header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val logoShape = RoundedCornerShape(16.dp)
                Box(
                    modifier = Modifier
                        .size(54.dp)
                        .clip(logoShape)
                        .background(Color(0xFFFFF0BF), logoShape)
                        .border(1.5.dp, CardBorder, logoShape),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_launcher_foreground),
                        contentDescription = locString(R.string.app_name),
                        modifier = Modifier.size(74.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = locString(R.string.app_name),
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextDark
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = locString(R.string.app_version, BuildConfig.VERSION_NAME),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = TextMuted
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Text(
                text = locString(R.string.debug_about_description),
                fontSize = 13.sp,
                lineHeight = 19.sp,
                color = TextDark.copy(alpha = 0.9f)
            )

            Spacer(modifier = Modifier.height(16.dp))

            // Side-by-side LinkedIn & GitHub pill buttons in Dazhboh palette
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AboutSocialPillButton(
                    label = locString(R.string.about_btn_linkedin),
                    iconRes = R.drawable.ic_social_linkedin,
                    onClick = { openExternalLink("https://www.linkedin.com/in/overchuk") },
                    modifier = Modifier.weight(1f)
                )
                AboutSocialPillButton(
                    label = locString(R.string.about_btn_github),
                    iconRes = R.drawable.ic_social_github,
                    onClick = { openExternalLink("https://github.com/chuuuk") },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Card 1: "Тест" (default collapsed)
        DebugAccordionCard(
            title = locString(R.string.debug_sim_title),
            subtitle = locString(R.string.debug_sim_subtitle),
            expanded = simExpanded,
            onToggle = { simExpanded = !simExpanded }
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                for (scenario in SimScenario.values()) {
                    val isSelected = scenario == currentScenario
                    val chipShape = RoundedCornerShape(12.dp)
                    val bgColor = if (isSelected) AccentAmber else InputBg
                    val borderColor = if (isSelected) AccentAmber else TextMuted.copy(alpha = 0.7f)

                    Box(
                        modifier = Modifier
                            .clip(chipShape)
                            .background(bgColor, chipShape)
                            .border(1.dp, borderColor, chipShape)
                            .clickable { currentScenario = scenario }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = scenario.label,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = TextDark
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            val themeChoices = listOf(
                WidgetThemeMode.DYNAMIC to locString(R.string.theme_mode_dynamic),
                WidgetThemeMode.GRAY to locString(R.string.theme_mode_gray),
                WidgetThemeMode.YELLOW to locString(R.string.theme_mode_yellow),
                WidgetThemeMode.BLUE to locString(R.string.theme_mode_blue),
                WidgetThemeMode.SYSTEM to locString(R.string.theme_mode_system)
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                for ((mode, label) in themeChoices) {
                    val isSelected = mode == previewThemeMode
                    val chipShape = CircleShape
                    Box(
                        modifier = Modifier
                            .clip(chipShape)
                            .background(if (isSelected) AccentAmber else InputBg, chipShape)
                            .border(1.dp, if (isSelected) AccentAmber else CardBorder, chipShape)
                            .clickable { previewThemeMode = mode }
                            .padding(horizontal = 11.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            fontSize = 12.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                            color = if (isSelected) Color.White else TextDark
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Test reminder notification button + delivery status
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = {
                        testNotifStatus = NotificationHelper.sendTestReminder(context, settings)
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AccentAmber.copy(alpha = 0.22f),
                        contentColor = TextDark
                    ),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    modifier = Modifier.border(1.dp, CardBorder, RoundedCornerShape(12.dp))
                ) {
                    Icon(
                        imageVector = Icons.Default.NotificationsActive,
                        contentDescription = null,
                        tint = TextDark,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = locString(R.string.debug_test_notification),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TextDark
                    )
                }

                testNotifStatus?.let { status ->
                    val statusText = when (status) {
                        TestNotificationStatus.SENT -> locString(R.string.debug_test_notif_sent)
                        TestNotificationStatus.SENT_SILENT -> locString(R.string.debug_test_notif_sent_silent)
                        TestNotificationStatus.SUPPRESSED_BY_DND -> locString(R.string.debug_test_notif_dnd)
                        TestNotificationStatus.PERMISSION_DENIED -> locString(R.string.debug_test_notif_denied)
                    }
                    val statusColor = when (status) {
                        TestNotificationStatus.SENT, TestNotificationStatus.SENT_SILENT -> Color(0xFF14532D)
                        TestNotificationStatus.SUPPRESSED_BY_DND -> TextMuted
                        TestNotificationStatus.PERMISSION_DENIED -> Color(0xFF991B1B)
                    }
                    Text(
                        text = statusText,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = statusColor
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // 2x2 Widget Preview mirroring the 2x2 Glance widget layout
            Text(
                text = locString(R.string.debug_preview_2x2),
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = TextDark
            )
            Spacer(modifier = Modifier.height(10.dp))
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Widget2x2PreviewCard(uiState = uiState)
            }

            Spacer(modifier = Modifier.height(18.dp))

            // 4x3 Live Dashboard Preview
            Text(
                text = locString(R.string.debug_preview_4x3),
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = TextDark
            )
            Spacer(modifier = Modifier.height(10.dp))

            DashboardCard(
                uiState = uiState,
                addressName = "Дім",
                queueName = "4.2"
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Card 2: "Журнал діагностики" — Diagnostic event & error log (default collapsed)
        DebugAccordionCard(
            title = locString(R.string.diag_log_title),
            subtitle = locString(R.string.diag_log_subtitle),
            expanded = diagLogExpanded,
            onToggle = { diagLogExpanded = !diagLogExpanded }
        ) {
            DiagnosticLogViewer(
                settings = settings,
                maxLogHeight = 340.dp
            )

            Spacer(modifier = Modifier.height(12.dp))

            // Export ScheduleHistoryStore snapshots as JSON via the system document picker,
            // with clipboard copy fallback and a brief status message on success/failure.
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = {
                        exportLauncher.launch(
                            HistoryExportHelper.createDocumentIntent(HistoryExportHelper.defaultFileName())
                        )
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = InputBg,
                        contentColor = TextDark
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp),
                    modifier = Modifier.border(1.dp, InputBorder, RoundedCornerShape(12.dp))
                ) {
                    Text(
                        text = locString(R.string.debug_export_history),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = TextDark,
                        maxLines = 1
                    )
                }
            }

            exportMessage?.let { msg ->
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (exportMessageColor == Color(0xFF14532D)) Icons.Default.Check else Icons.Default.Error,
                        contentDescription = null,
                        tint = exportMessageColor,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = msg,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = exportMessageColor,
                        maxLines = 2
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Card 3: "Що нового" — Release changelog (default collapsed)
        DebugAccordionCard(
            title = locString(R.string.debug_whats_new_title),
            subtitle = locString(R.string.debug_whats_new_subtitle),
            expanded = changelogExpanded,
            onToggle = { changelogExpanded = !changelogExpanded }
        ) {
            val releases = if (LocaleHelper.isEnglish(context, settings.language)) {
                changelogReleasesEn
            } else {
                changelogReleasesUk
            }
            releases.forEachIndexed { idx, release ->
                if (idx > 0) {
                    Spacer(modifier = Modifier.height(10.dp))
                    HorizontalDivider(color = ScreenBorder, thickness = 1.dp)
                    Spacer(modifier = Modifier.height(10.dp))
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .background(AccentAmber, RoundedCornerShape(10.dp))
                            .padding(horizontal = 10.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = release.version,
                            color = TextDark,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    if (release.tag != null) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "·  ${locString(R.string.release_tag)}",
                            color = TextMuted,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                for (bullet in release.bullets) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 5.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Text(
                            text = "•",
                            color = TextDark,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(end = 6.dp)
                        )
                        Text(
                            text = bullet,
                            color = TextDark,
                            fontSize = 13.sp,
                            lineHeight = 18.sp
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))
    }
}

/**
 * Compose mirror of the 2×2 Glance widget layout, proportions, colors, and emergency typography
 * so all states can be previewed cleanly inside the Debug screen.
 */
@Composable
fun Widget2x2PreviewCard(
    uiState: WidgetUiState,
    modifier: Modifier = Modifier
) {
    val cardShape = RoundedCornerShape(22.dp)
    val isDarkShell = uiState.themeShell == WidgetThemeShell.BLUE
    val useActiveGrayBar = uiState.themeShell == WidgetThemeShell.GRAY &&
        (uiState.kind == State.ON || uiState.kind == State.OFF)
    val (cardBg, cardBorder, textColor, mutedColor, countdownColor, barFill, barTrack) = when (uiState.themeShell) {
        WidgetThemeShell.YELLOW -> Widget2x2Colors(
            Color(0xFFFFF2C6), Color(0xFFF0CB63), Color(0xFF2B1E00), Color(0xFF7A6020),
            Color(0xFF2B1E00), Color(0xFFF5A623), Color(0xFFF3D98A)
        )
        WidgetThemeShell.BLUE -> Widget2x2Colors(
            Color(0xFF1E1B3A), Color(0xFF4A4E78), Color(0xFFF8FAFC), Color(0xFFA5ADD8),
            Color(0xFFC4B5FD), Color(0xFF9B8CFF), Color(0xFF353162)
        )
        WidgetThemeShell.GRAY -> Widget2x2Colors(
            Color(0xFFE5E7EB), Color(0xFF9CA3AF), Color(0xFF1F2937), Color(0xFF4B5563),
            Color(0xFF1F2937),
            if (useActiveGrayBar) Color(0xFF6B7280) else Color(0xFF9CA3AF),
            Color(0xFFCBD0D7)
        )
    }

    val isEmergency = uiState.kind == State.EMERGENCY

    Box(
        modifier = modifier
            .size(174.dp)
            .background(cardBg, cardShape)
            .border(1.5.dp, cardBorder, cardShape)
            .padding(11.dp)
    ) {
        if (uiState.kind == State.NOT_CONFIGURED) {
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                BulbIcon(state = State.NOT_CONFIGURED, size = 40.dp, isDarkShell = isDarkShell)
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = locString(R.string.not_configured_title),
                    color = textColor,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = locString(R.string.not_configured_hint),
                    color = mutedColor,
                    fontSize = 10.sp,
                    textAlign = TextAlign.Center
                )
            }
        } else if (uiState.kind == State.NO_DATA || (uiState.kind == State.UNKNOWN && uiState.current == null)) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Compact2x2Capsule(uiState = uiState, modifier = Modifier.weight(1f, fill = false))
                    Spacer(modifier = Modifier.width(4.dp))
                    BulbIcon(state = uiState.kind, size = 24.dp, isDarkShell = isDarkShell)
                }
                Text(
                    text = "${locString(R.string.updated_at_prefix)} ${uiState.updatedAt}",
                    color = mutedColor,
                    fontSize = 10.sp,
                    maxLines = 1
                )
            }
        } else {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                // Upper/middle content + balanced top-right icon mirroring Widget2x2
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        // 1. Top capsule with guaranteed clearance from warning (!) / bulb icon
                        if (isEmergency) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Compact2x2Capsule(uiState = uiState, modifier = Modifier.weight(1f, fill = false))
                                Spacer(modifier = Modifier.width(6.dp))
                                BulbIcon(state = uiState.kind, size = 24.dp, isDarkShell = isDarkShell)
                            }
                        } else {
                            Box(modifier = Modifier.fillMaxWidth().padding(end = 38.dp)) {
                                Compact2x2Capsule(uiState = uiState)
                            }
                        }

                        // 2. "Зараз" / "За графіком" + interval
                        Column(modifier = Modifier.fillMaxWidth()) {
                            val curDotColor = when (uiState.current?.state) {
                                PowerState.ON -> Color(0xFF2FB36B)
                                PowerState.OFF -> if (isDarkShell) Color(0xFFFF5A5F) else Color(0xFFE5484D)
                                else -> Color(0xFF9CA3AF)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(modifier = Modifier.size(6.dp).background(curDotColor, CircleShape))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = locString(R.string.now_label),
                                    color = mutedColor,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1
                                )
                            }
                            Text(
                                text = uiState.current?.formatRange() ?: "",
                                color = if (isEmergency && uiState.themeShell == WidgetThemeShell.GRAY) Color(0xFF374151) else textColor,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }

                        // 3 & 4. Next + Countdown (or swapped prominent Next + muted emergency warning in EMERGENCY)
                        Column(modifier = Modifier.fillMaxWidth()) {
                            val nextDotColor = when (val n = uiState.next) {
                                is NextInfo.Interval -> when (n.state) {
                                    PowerState.ON -> Color(0xFF2FB36B)
                                    PowerState.OFF -> if (isDarkShell) Color(0xFFFF5A5F) else Color(0xFFE5484D)
                                    PowerState.UNKNOWN -> Color(0xFF9CA3AF)
                                }
                                NextInfo.NotPublished -> Color(0xFF9CA3AF)
                            }
                            val nextText = when (val n = uiState.next) {
                                is NextInfo.Interval -> "${locString(R.string.next_label)} ${n.formatRange()}"
                                NextInfo.NotPublished -> "${locString(R.string.next_label)} ${locString(R.string.not_published)}"
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(if (isEmergency) 7.dp else 6.dp)
                                        .background(nextDotColor, CircleShape)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = nextText,
                                    color = if (isEmergency) textColor else mutedColor,
                                    fontSize = if (isEmergency) {
                                        if (uiState.next is NextInfo.Interval) 13.sp else 11.sp
                                    } else 10.sp,
                                    fontWeight = if (isEmergency) FontWeight.Bold else FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            if (isEmergency) {
                                Text(
                                    text = locString(R.string.state_emergency_warning),
                                    color = mutedColor,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1
                                )
                            } else if (uiState.countdown != null) {
                                Text(
                                    text = uiState.countdown.formatTime(),
                                    color = countdownColor,
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    if (!isEmergency) {
                        BulbIcon(
                            state = uiState.kind,
                            size = 34.dp,
                            isDarkShell = isDarkShell,
                            modifier = Modifier.align(Alignment.TopEnd)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(3.dp))

                // 5 & 6. Progress bar + updated
                Column(modifier = Modifier.fillMaxWidth()) {
                    ProgressBarWithThumb(
                        progress = uiState.progress,
                        fillColor = barFill,
                        trackColor = barTrack,
                        thumbBorderColor = barFill
                    )
                    Spacer(modifier = Modifier.height(1.dp))
                    Text(
                        text = "${locString(R.string.updated_at_prefix)} ${uiState.updatedAt}",
                        color = mutedColor,
                        fontSize = 10.sp,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

private data class Widget2x2Colors(
    val cardBg: Color,
    val cardBorder: Color,
    val textColor: Color,
    val mutedColor: Color,
    val countdownColor: Color,
    val barFill: Color,
    val barTrack: Color
)

@Composable
private fun Compact2x2Capsule(
    uiState: WidgetUiState,
    modifier: Modifier = Modifier
) {
    val palette = uiState.palette
    val label = when (uiState.kind) {
        State.ON -> locString(R.string.state_power_on)
        State.OFF -> locString(R.string.state_power_off)
        State.EMERGENCY -> locString(R.string.state_emergency)
        State.UNKNOWN -> uiState.todayLine.ifBlank { locString(R.string.format_changed) }
        State.NO_DATA -> locString(R.string.no_schedule)
        State.NOT_CONFIGURED -> locString(R.string.not_configured_title)
    }
    Row(
        modifier = modifier
            .background(Color(palette.capsuleBg), RoundedCornerShape(12.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .background(Color(palette.capsuleDot), CircleShape)
        )
        Spacer(modifier = Modifier.width(5.dp))
        Text(
            text = label,
            color = Color(palette.capsuleText),
            fontSize = if (uiState.kind == State.EMERGENCY) 9.5.sp else 11.sp,
            fontWeight = FontWeight.Bold,
            maxLines = if (uiState.kind == State.EMERGENCY) 2 else 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun AboutSocialPillButton(
    label: String,
    iconRes: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val pillShape = CircleShape
    Row(
        modifier = modifier
            .height(42.dp)
            .clip(pillShape)
            .background(Color(0xFFFFF8E1), pillShape)
            .border(1.2.dp, AccentAmber, pillShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            painter = painterResource(id = iconRes),
            contentDescription = label,
            tint = TextDark,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = label,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = TextDark,
            maxLines = 1
        )
    }
}

@Composable
private fun DebugAccordionCard(
    title: String,
    subtitle: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    content: @Composable () -> Unit
) {
    val cardShape = RoundedCornerShape(20.dp)
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(durationMillis = 220),
        label = "accordionChevron"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(CardBg, cardShape)
            .border(1.5.dp, CardBorder, cardShape)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggle)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text(
                    text = title,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextDark
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    fontSize = 12.sp,
                    color = TextMuted
                )
            }
            Icon(
                imageVector = Icons.Default.KeyboardArrowDown,
                contentDescription = null,
                tint = TextDark,
                modifier = Modifier
                    .size(22.dp)
                    .graphicsLayer { rotationZ = chevronRotation }
            )
        }

        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(tween(240)) + fadeIn(tween(200)),
            exit = shrinkVertically(tween(200)) + fadeOut(tween(150))
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                HorizontalDivider(color = ScreenBorder, thickness = 1.dp)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                ) {
                    content()
                }
            }
        }
    }
}

@Preview(name = "Power ON 4x3", showBackground = true)
@Composable
fun PreviewPowerOn() {
    DazhbohTheme {
        val (state, _) = MockScheduleFactory.getSchedule(SimScenario.POWER_ON)
        Box(modifier = Modifier.padding(16.dp)) {
            DashboardCard(uiState = state, addressName = "Дім", queueName = "4.2")
        }
    }
}

@Preview(name = "Power OFF 4x3", showBackground = true)
@Composable
fun PreviewPowerOff() {
    DazhbohTheme {
        val (state, _) = MockScheduleFactory.getSchedule(SimScenario.POWER_OFF)
        Box(modifier = Modifier.padding(16.dp)) {
            DashboardCard(uiState = state, addressName = "Дім", queueName = "4.2")
        }
    }
}

@Preview(name = "Emergency 4x3", showBackground = true)
@Composable
fun PreviewEmergency() {
    DazhbohTheme {
        val (state, _) = MockScheduleFactory.getSchedule(SimScenario.EMERGENCY)
        Box(modifier = Modifier.padding(16.dp)) {
            DashboardCard(uiState = state, addressName = "Дім", queueName = "4.2")
        }
    }
}

@Preview(name = "Emergency 2x2", showBackground = true)
@Composable
fun PreviewEmergency2x2() {
    DazhbohTheme {
        val (state, _) = MockScheduleFactory.getSchedule(SimScenario.EMERGENCY)
        Box(modifier = Modifier.padding(16.dp)) {
            Widget2x2PreviewCard(uiState = state)
        }
    }
}

@Preview(name = "Not Configured 4x3", showBackground = true)
@Composable
fun PreviewNotConfigured() {
    DazhbohTheme {
        val (state, _) = MockScheduleFactory.getSchedule(SimScenario.NOT_CONFIGURED)
        Box(modifier = Modifier.padding(16.dp)) {
            DashboardCard(uiState = state, addressName = "", queueName = "")
        }
    }
}

@Preview(name = "End of Day Same Tomorrow 2x2", showBackground = true)
@Composable
fun PreviewEndOfDay2x2() {
    DazhbohTheme {
        val (state, _) = MockScheduleFactory.getSchedule(SimScenario.END_OF_DAY_SAME_TOMORROW)
        Box(modifier = Modifier.padding(16.dp)) {
            Widget2x2PreviewCard(uiState = state)
        }
    }
}

@Preview(name = "Tomorrow Not Published 2x2", showBackground = true)
@Composable
fun PreviewTomorrowNotPublished2x2() {
    DazhbohTheme {
        val (state, _) = MockScheduleFactory.getSchedule(SimScenario.TOMORROW_NOT_PUBLISHED)
        Box(modifier = Modifier.padding(16.dp)) {
            Widget2x2PreviewCard(uiState = state)
        }
    }
}
