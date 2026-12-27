package app.maktaba.reader.convert

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A paragraph set whole in bold, with no style to say it is a title: when it is one, and when it is
 * only prose that happens to be bold.
 */
class DocxTitleTest {

    @Test
    fun aShortLineSetWholeInBoldIsATitle() {
        assertTrue(DocxToPdf.titleLike("مقدمة ابن خلدون", true, false, false))
        assertTrue(DocxToPdf.titleLike("الباب الأول", true, false, false))
        assertTrue(DocxToPdf.titleLike("أ".repeat(DocxToPdf.TITLE_MOST), true, false, false))
    }

    @Test
    fun proseSetInBoldIsNotATitle() {
        // Longer than a title, and ending the way a sentence ends.
        assertFalse(DocxToPdf.titleLike("أ".repeat(DocxToPdf.TITLE_MOST + 1), true, false, false))
        assertFalse(DocxToPdf.titleLike("هذا متن.", true, false, false))
        assertFalse(DocxToPdf.titleLike("ما معنى هذا؟", true, false, false))
        assertFalse(DocxToPdf.titleLike("تمهيد!", true, false, false))
        assertFalse(DocxToPdf.titleLike("خاتمة…", true, false, false))
    }

    @Test
    fun aListItemAndACaptionAreNotTitles() {
        assertFalse("عنصر قايمة", DocxToPdf.titleLike("الباب الأول", true, true, false))
        assertFalse("تعليق صورة", DocxToPdf.titleLike("صورة الباب", true, false, true))
    }

    @Test
    fun aPictureStandingAloneLeavesNoCaptionBehind() {
        val captions = DocxToPdf.Captions()
        captions.picture()   // the image, in a paragraph of its own
        captions.paragraph() // the </p> that ends that paragraph
        assertFalse("العنوان اللي بعدها عنوان، مش تعليق", captions.isCaption())
    }

    @Test
    fun aPictureWithWordsBesideItMakesThoseWordsItsCaption() {
        val captions = DocxToPdf.Captions()
        captions.picture()
        assertTrue(captions.isCaption())
        captions.paragraph()
        assertFalse(captions.isCaption())
    }

    @Test
    fun onlyBoldOpensAPage() {
        assertFalse(DocxToPdf.titleLike("الباب الأول", false, false, false))
        assertFalse(DocxToPdf.titleLike("", true, false, false))
    }

    @Test
    fun aChapterLineGetsTheLongerLength() {
        // It names a chapter, so it is allowed the length that rule already allows.
        val named = "الفصل " + "أ".repeat(50)
        assertTrue(named.length in (DocxToPdf.TITLE_MOST + 1)..Chapter.MOST)
        assertTrue(DocxToPdf.titleLike(named, true, false, false))
        // Longer than that, it is prose whatever it begins with.
        val long = "مقدمة " + "أ".repeat(70)
        assertTrue(long.length > Chapter.MOST)
        assertFalse(DocxToPdf.titleLike(long, true, false, false))
    }
}
