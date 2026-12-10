package app.maktaba.reader.ui

/**
 * The words this app puts on screen that he has not written himself, kept in one place so one
 * change fixes every place they appear. Anything he has named stays in the code where he wrote it.
 *
 * ICON is provisional and open with him: he says «وسم» for the window's symbol, and «وسم» is
 * already Label in his glossary, so one word currently means two things. When he settles it, this
 * is the only line that changes for the symbol; the Label word changes wherever Label is written.
 */
object Words {
    const val ICON = "وسم"
    const val ADD_WINDOW = "نافذة جديدة"
    const val WINDOW_NAME = "اسم النافذة"
    const val WINDOW_FUNCTION = "وظيفتها"
    const val ADD = "إضافة"
    const val CANCEL = "إلغاء"
    const val DELETE = "حذف"
    const val RESTORE = "استعادة"
    const val WINDOWS_SUBTITLE = "اختر ما ستُظهره من قوائم"
    const val TRASH_EMPTY = "لا شيء في المحذوفات"
    const val GONE_FOREVER = "تُحذَف هذه النافذة نهائيًا، ولا سبيل إلى استعادتها."

    fun deleteQuestion(label: String): String = "أتحذف «$label»؟"
}
