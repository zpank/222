package com.example.izhengine

import kotlin.math.round
import kotlin.random.Random

enum class Tool(val label: String) {
    HANDS("Руки"), WRENCH("Ключ"), SCREW("Отвёртка"), HAMMER("Молоток"),
    DRIFT("Оправка"), PULLER("Съёмник"), FEELER("Щуп")
}

const val TAPS = 0
const val HEAT = 1
const val SHIM = 2

class Part(
    val name: String,
    val tool: Tool,
    val taps: Int = 1,
    val phase: Int = 0,
    val even: Boolean = false,
    val trap: String? = null
) {
    var prog = 0
    var gap = 0f          // только для шайб: измеренный зазор без шайбы
    var measured = false
    var ok = false
    val done: Boolean get() = prog >= taps
}

/** Что показывать на схеме двигателя. */
class Vis {
    var cyl = true
    var piston = true
    var cover = true
    var crank = true
    var shafts = true
    var bOld = true
    var bNew = false
}

class Step(
    val title: String,
    val kind: Int,
    val hint: String,
    val parts: List<Part> = emptyList(),
    val hot: Boolean = false,
    val onDone: (Vis) -> Unit = {}
)

val SHIMS = floatArrayOf(0.2f, 0.4f, 0.5f, 0.8f, 1.0f, 1.2f)

fun r2(x: Float): Float = round(x * 100f) / 100f

/** Точка регулировки: зазор = (подходящая шайба) + остаточный зазор 0,12–0,28 мм. */
fun shimPoint(name: String, rnd: Random, thick: Boolean?): Part {
    val pool = when (thick) {
        true -> floatArrayOf(0.8f, 1.0f, 1.2f)
        false -> floatArrayOf(0.2f, 0.4f, 0.5f)
        null -> SHIMS
    }
    val t = pool[rnd.nextInt(pool.size)]
    val rest = 0.12f + rnd.nextFloat() * 0.16f
    return Part(name, Tool.FEELER).also { it.gap = r2(t + rest) }
}

fun buildSteps(rnd: Random): List<Step> {
    fun many(n: String, c: Int, t: Tool, taps: Int, ph: Int, even: Boolean) =
        (1..c).map { Part("$n $it", t, taps, ph, even) }

    val thicker = rnd.nextBoolean()
    val gasket = if (thicker)
        "Прокладка: была 0,30 мм, новая 0,50 мм — толще. Коленвал получит люфт (стуки): нужна шайба потолще. Допуск остатка 0,10–0,30 мм."
    else
        "Прокладка: была 0,30 мм, новая 0,20 мм — тоньше. Подшипники зажмёт: нужна шайба потоньше. Допуск остатка 0,10–0,30 мм."

    return listOf(
        Step("Снять цилиндр", TAPS,
            "Ослабьте гайки цилиндра по кругу, затем снимите цилиндр.",
            many("Гайка цилиндра", 4, Tool.WRENCH, 2, 0, true) + Part("Цилиндр", Tool.HANDS, 1, 1)
        ) { it.cyl = false },

        Step("Снять поршень", TAPS,
            "Выньте стопорные кольца пальца, выбейте палец оправкой, снимите поршень.",
            listOf(
                Part("Стопорное кольцо 1", Tool.SCREW), Part("Стопорное кольцо 2", Tool.SCREW),
                Part("Поршневой палец", Tool.DRIFT, 2, 1), Part("Поршень", Tool.HANDS, 1, 2)
            )
        ) { it.piston = false },

        Step("Подготовка к разъёму", TAPS,
            "Сначала механизм переключения и вилки, затем застопорите КПП (включите 1-ю и 4-ю — кулачки шестерён соединятся), потом навесное.",
            listOf(
                Part("Механизм переключения и вилки", Tool.WRENCH, 1, 0),
                Part("Застопорить КПП (1-я и 4-я)", Tool.HANDS, 1, 1),
                Part("Маховик магдино", Tool.PULLER, 2, 2),
                Part("Звёздочки", Tool.WRENCH, 1, 2),
                Part("Сцепление", Tool.WRENCH, 2, 2),
                Part("Пусковой механизм", Tool.WRENCH, 1, 2),
                Part("Педаль переключения", Tool.WRENCH, 1, 2)
            )
        ),

        Step("Винты картера", TAPS,
            "Выкрутите все винты, стягивающие половины картера. Равномерно, по кругу.",
            many("Винт картера", 8, Tool.SCREW, 2, 0, true)
        ),

        Step("Разъединить картер", TAPS,
            "Не бейте по цапфам коленвала! Разъединяйте деревянными клиньями, забивая их по очереди, без перекосов.",
            many("Клин", 4, Tool.HAMMER, 2, 0, true) + listOf(
                Part("Цапфа коленвала", Tool.HAMMER, 1, 0,
                    trap = "Нельзя бить по цапфам! Коленвал сядет глубже в щёки или деформируется шатунный палец."),
                Part("Правая половина картера", Tool.HANDS, 1, 1)
            )
        ) { it.cover = false },

        Step("Вынуть коленвал и валы", TAPS,
            "Коленвал выпрессовывают приспособлением. Первичный вал мог остаться в правой половине — проверьте.",
            listOf(
                Part("Коленвал", Tool.PULLER, 3, 0),
                Part("Первичный вал", Tool.HANDS, 1, 1),
                Part("Вторичный вал", Tool.HANDS, 1, 1),
                Part("Барабан переключения", Tool.HANDS, 1, 1)
            )
        ) { it.crank = false; it.shafts = false },

        Step("Выпрессовать старое", TAPS,
            "Головка съёмника должна упираться в наружное кольцо подшипника. Старые сальники — долой.",
            listOf(
                Part("Подшипник коленвала лев.", Tool.PULLER, 2),
                Part("Подшипник коленвала прав.", Tool.PULLER, 2),
                Part("Подшипник первичного вала", Tool.PULLER, 2),
                Part("Подшипник вторичного вала", Tool.PULLER, 2),
                Part("Сальник коленвала", Tool.SCREW),
                Part("Сальник вала", Tool.SCREW)
            )
        ) { it.bOld = false },

        Step("Нагреть картер", HEAT,
            "Подшипники запрессовывают в картер, нагретый до ~100 °C (например, в духовке). Держите «Греть», нажмите «Достать», когда температура в зелёной зоне."
        ),

        Step("Новые подшипники", TAPS,
            "Сначала стопорное кольцо и дистанционные шайбы. Затем оправкой запрессуйте подшипники до упора, пока картер горячий (не ниже 60 °C).",
            listOf(
                Part("Стопорное кольцо", Tool.HANDS, 1, 0),
                Part("Дистанционные шайбы", Tool.HANDS, 1, 0),
                Part("Подшипник коленвала лев. (в обойме)", Tool.DRIFT, 2, 1),
                Part("Подшипник коленвала прав.", Tool.DRIFT, 2, 1),
                Part("Подшипник первичного вала", Tool.DRIFT, 2, 1),
                Part("Подшипник вторичного вала", Tool.DRIFT, 2, 1)
            ),
            hot = true
        ) { it.bNew = true },

        Step("Новые сальники", TAPS,
            "Сальники укладывают в правую половину. Левый сальник коленвала уже запрессован в обойме вместе с подшипником.",
            listOf(
                Part("Смазать губки сальников", Tool.HANDS, 1, 0),
                Part("Сальник коленвала прав.", Tool.DRIFT, 1, 1),
                Part("Сальник вала прав.", Tool.DRIFT, 1, 1)
            )
        ),

        Step("Собрать валы КПП", TAPS,
            "Учебная схема (не по каталогу!): наберите вал по порядку — от упорной шайбы до стопорного кольца.",
            listOf(
                Part("Упорная шайба", Tool.HANDS, 1, 0),
                Part("Шестерня 1-й передачи", Tool.HANDS, 1, 1),
                Part("Шестерня 2-й передачи", Tool.HANDS, 1, 2),
                Part("Шестерня 3-й передачи", Tool.HANDS, 1, 3),
                Part("Шестерня 4-й передачи", Tool.HANDS, 1, 4),
                Part("Стопорное кольцо вала", Tool.SCREW, 1, 5)
            )
        ),

        Step("Шайбы КПП", SHIM,
            "Измерьте осевой зазор щупом, затем подберите регулировочную шайбу. Остаточный зазор должен быть 0,10–0,30 мм (учебный допуск).",
            listOf(
                shimPoint("Первичный вал", rnd, null),
                shimPoint("Вторичный вал", rnd, null),
                shimPoint("Барабан переключения", rnd, null)
            )
        ),

        Step("Коленвал и валы в картер", TAPS,
            "Установите коленвал и валы КПП в левую половину картера.",
            listOf(
                Part("Коленвал в левую половину", Tool.PULLER, 3, 0),
                Part("Первичный вал", Tool.HANDS, 1, 1),
                Part("Вторичный вал", Tool.HANDS, 1, 1),
                Part("Барабан переключения", Tool.HANDS, 1, 1)
            )
        ) { it.crank = true; it.shafts = true },

        Step("Шайба коленвала", SHIM, gasket,
            listOf(shimPoint("Осевой люфт коленвала", rnd, thicker))
        ),

        Step("Прокладка и лак", TAPS,
            "Стыки смажьте бакелитовым лаком (или нитрокраской), на левую половину положите бумажную прокладку, наденьте правую.",
            listOf(
                Part("Бакелитовый лак на стыки", Tool.HANDS, 1, 0),
                Part("Бумажная прокладка", Tool.HANDS, 1, 1),
                Part("Правая половина картера", Tool.HANDS, 1, 2)
            )
        ) { it.cover = true },

        Step("Стянуть картер", TAPS,
            "Завёртывайте винты равномерно и аккуратно, по кругу, иначе картер поведёт.",
            many("Винт картера", 8, Tool.SCREW, 3, 0, true)
        ),

        Step("Поршень и цилиндр", TAPS,
            "Поршень, палец, стопорные кольца, затем цилиндр и гайки крест-накрест.",
            listOf(
                Part("Поршень", Tool.HANDS, 1, 0),
                Part("Поршневой палец", Tool.DRIFT, 2, 1),
                Part("Стопорное кольцо 1", Tool.SCREW, 1, 2),
                Part("Стопорное кольцо 2", Tool.SCREW, 1, 2),
                Part("Цилиндр", Tool.HANDS, 1, 3)
            ) + many("Гайка цилиндра", 4, Tool.WRENCH, 2, 4, true)
        ) { it.piston = true; it.cyl = true },

        Step("Навесное", TAPS,
            "Навесные узлы ставят в порядке, обратном разборке. Стопор КПП снимайте в конце.",
            listOf(
                Part("Механизм переключения и вилки", Tool.WRENCH, 1, 0),
                Part("Сцепление", Tool.WRENCH, 2, 1),
                Part("Пусковой механизм", Tool.WRENCH, 1, 1),
                Part("Звёздочки", Tool.WRENCH, 1, 1),
                Part("Маховик магдино", Tool.WRENCH, 2, 2),
                Part("Педаль переключения", Tool.WRENCH, 1, 2),
                Part("Снять стопор КПП", Tool.HANDS, 1, 3)
            )
        ),

        Step("Проверка", TAPS,
            "Проверьте: валы вращаются легко, передачи включаются чётко.",
            listOf(
                Part("Провернуть коленвал", Tool.HANDS, 2, 0),
                Part("Включить передачи 1–4", Tool.HANDS, 4, 1)
            )
        )
    )
}
