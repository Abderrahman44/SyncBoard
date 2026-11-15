package org.abdat.syncboard.game.data

import org.abdat.syncboard.game.domain.Deck
import org.abdat.syncboard.game.domain.GameObject
import org.abdat.syncboard.session.domain.ObjectPicture

/**
 * Built-in read-only decks in English, French and Arabic (design D11, game-decks spec).
 */
object BuiltInDecks {

    const val ID_EN: String = "builtin-en"
    const val ID_FR: String = "builtin-fr"
    const val ID_AR: String = "builtin-ar"
    const val DEFAULT_ID: String = ID_EN

    const val LANG_EN: String = "English"
    const val LANG_FR: String = "Français"
    const val LANG_AR: String = "العربية"

    data class Row(
        val key: String,
        val emoji: String,
        val enName: String,
        val enAliases: List<String> = emptyList(),
        val frName: String,
        val frAliases: List<String> = emptyList(),
        val arName: String,
        val arAliases: List<String> = emptyList(),
    )

    val rows: List<Row> = listOf(
        Row("apple", "🍎", "apple", emptyList(), "pomme", emptyList(), "تفاحة", emptyList()),
        Row("banana", "🍌", "banana", emptyList(), "banane", emptyList(), "موزة", listOf("موز")),
        Row("car", "🚗", "car", listOf("automobile"), "voiture", listOf("auto"), "سيارة", emptyList()),
        Row("bicycle", "🚲", "bicycle", listOf("bike"), "vélo", listOf("bicyclette"), "دراجة", emptyList()),
        Row("airplane", "✈️", "airplane", listOf("plane"), "avion", emptyList(), "طائرة", emptyList()),
        Row("boat", "⛵", "boat", emptyList(), "bateau", emptyList(), "قارب", emptyList()),
        Row("house", "🏠", "house", listOf("home"), "maison", emptyList(), "منزل", listOf("بيت")),
        Row("tree", "🌳", "tree", emptyList(), "arbre", emptyList(), "شجرة", emptyList()),
        Row("flower", "🌸", "flower", emptyList(), "fleur", emptyList(), "زهرة", listOf("وردة")),
        Row("sun", "☀️", "sun", emptyList(), "soleil", emptyList(), "شمس", emptyList()),
        Row("moon", "🌙", "moon", emptyList(), "lune", emptyList(), "قمر", emptyList()),
        Row("star", "⭐", "star", emptyList(), "étoile", emptyList(), "نجمة", emptyList()),
        Row("cloud", "☁️", "cloud", emptyList(), "nuage", emptyList(), "سحابة", listOf("غيمة")),
        Row("umbrella", "☂️", "umbrella", emptyList(), "parapluie", emptyList(), "مظلة", emptyList()),
        Row("cat", "🐱", "cat", emptyList(), "chat", emptyList(), "قطة", listOf("قط")),
        Row("dog", "🐶", "dog", emptyList(), "chien", emptyList(), "كلب", emptyList()),
        Row("fish", "🐟", "fish", emptyList(), "poisson", emptyList(), "سمكة", emptyList()),
        Row("bird", "🐦", "bird", emptyList(), "oiseau", emptyList(), "طائر", listOf("عصفور")),
        Row("snake", "🐍", "snake", emptyList(), "serpent", emptyList(), "ثعبان", listOf("أفعى")),
        Row("elephant", "🐘", "elephant", emptyList(), "éléphant", emptyList(), "فيل", emptyList()),
        Row("giraffe", "🦒", "giraffe", emptyList(), "girafe", emptyList(), "زرافة", emptyList()),
        Row("camel", "🐪", "camel", emptyList(), "chameau", emptyList(), "جمل", emptyList()),
        Row("palmtree", "🌴", "palm tree", emptyList(), "palmier", emptyList(), "نخلة", emptyList()),
        Row("key", "🔑", "key", emptyList(), "clé", listOf("clef"), "مفتاح", emptyList()),
        Row("clock", "⏰", "clock", listOf("alarm clock"), "horloge", listOf("réveil"), "ساعة", listOf("منبه")),
        Row("book", "📖", "book", emptyList(), "livre", emptyList(), "كتاب", emptyList()),
        Row("pencil", "✏️", "pencil", emptyList(), "crayon", emptyList(), "قلم رصاص", listOf("قلم")),
        Row("scissors", "✂️", "scissors", emptyList(), "ciseaux", emptyList(), "مقص", emptyList()),
        Row("glasses", "👓", "glasses", emptyList(), "lunettes", emptyList(), "نظارات", listOf("نظارة")),
        Row("hat", "🎩", "hat", emptyList(), "chapeau", emptyList(), "قبعة", emptyList()),
        Row("shoe", "👟", "shoe", listOf("sneaker"), "chaussure", listOf("basket"), "حذاء", emptyList()),
        Row("ball", "⚽", "ball", listOf("football"), "ballon", emptyList(), "كرة", emptyList()),
        Row("guitar", "🎸", "guitar", emptyList(), "guitare", emptyList(), "قيثارة", listOf("غيتار")),
        Row("phone", "📱", "phone", listOf("smartphone"), "téléphone", listOf("portable"), "هاتف", listOf("جوال")),
        Row("computer", "💻", "computer", listOf("laptop"), "ordinateur", emptyList(), "حاسوب", listOf("كمبيوتر")),
        Row("lightbulb", "💡", "light bulb", listOf("lamp"), "ampoule", emptyList(), "مصباح", emptyList()),
        Row("rocket", "🚀", "rocket", emptyList(), "fusée", emptyList(), "صاروخ", emptyList()),
        Row("heart", "❤️", "heart", emptyList(), "cœur", emptyList(), "قلب", emptyList()),
        Row("pizza", "🍕", "pizza", emptyList(), "pizza", emptyList(), "بيتزا", emptyList()),
        Row("icecream", "🍦", "ice cream", emptyList(), "glace", emptyList(), "مثلجات", listOf("آيس كريم")),
        Row("cake", "🎂", "cake", emptyList(), "gâteau", emptyList(), "كعكة", listOf("حلوى")),
        Row("cup", "☕", "cup", listOf("mug"), "tasse", emptyList(), "فنجان", listOf("كوب")),
        Row("bread", "🍞", "bread", emptyList(), "pain", emptyList(), "خبز", emptyList()),
        Row("egg", "🥚", "egg", emptyList(), "œuf", emptyList(), "بيضة", emptyList()),
        Row("carrot", "🥕", "carrot", emptyList(), "carotte", emptyList(), "جزرة", emptyList()),
        Row("mountain", "⛰️", "mountain", emptyList(), "montagne", emptyList(), "جبل", emptyList()),
        Row("rainbow", "🌈", "rainbow", emptyList(), "arc-en-ciel", emptyList(), "قوس قزح", emptyList()),
        Row("snowman", "⛄", "snowman", emptyList(), "bonhomme de neige", emptyList(), "رجل الثلج", listOf("رجل ثلج")),
        Row("train", "🚆", "train", emptyList(), "train", emptyList(), "قطار", emptyList()),
        Row("bridge", "🌉", "bridge", emptyList(), "pont", emptyList(), "جسر", emptyList()),
    )

    val englishDeck: Deck by lazy {
        Deck(
            id = ID_EN,
            name = "Everyday things",
            objects = rows.map {
                GameObject(
                    name = it.enName,
                    aliases = it.enAliases,
                    picture = ObjectPicture.Emoji(it.emoji),
                )
            },
            isBuiltIn = true,
            language = LANG_EN,
        )
    }

    val frenchDeck: Deck by lazy {
        Deck(
            id = ID_FR,
            name = "Objets du quotidien",
            objects = rows.map {
                GameObject(
                    name = it.frName,
                    aliases = it.frAliases,
                    picture = ObjectPicture.Emoji(it.emoji),
                )
            },
            isBuiltIn = true,
            language = LANG_FR,
        )
    }

    val arabicDeck: Deck by lazy {
        Deck(
            id = ID_AR,
            name = "أشياء يومية",
            objects = rows.map {
                GameObject(
                    name = it.arName,
                    aliases = it.arAliases,
                    picture = ObjectPicture.Emoji(it.emoji),
                )
            },
            isBuiltIn = true,
            language = LANG_AR,
        )
    }

    val all: List<Deck> by lazy {
        listOf(englishDeck, frenchDeck, arabicDeck)
    }

    fun get(id: String): Deck? = all.firstOrNull { it.id == id }

    fun has(id: String): Boolean = all.any { it.id == id }
}
