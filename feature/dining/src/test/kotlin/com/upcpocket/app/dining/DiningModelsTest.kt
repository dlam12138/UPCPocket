package com.upcpocket.app.dining

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class DiningModelsTest {

    @Test
    fun schoolEmailValidationMatchesBackendContract() {
        assertNull(validateSchoolEmail("  Student.01@S.UPC.EDU.CN "))
        assertNull(validateSchoolEmail("teacher_2@upc.edu.cn"))
        assertNotNull(validateSchoolEmail("stu+1@s.upc.edu.cn"))
        assertNotNull(validateSchoolEmail("stu..1@s.upc.edu.cn"))
        assertNotNull(validateSchoolEmail("stu@gmail.com"))
        assertNotNull(validateSchoolEmail("stu@evil.s.upc.edu.cn"))
    }

    @Test
    fun otpNicknamePasswordValidation() {
        assertNull(validateOtpCode("012345"))
        assertNotNull(validateOtpCode("12ab56"))
        assertNull(validateNickname("珠山食客"))
        assertNotNull(validateNickname("a"))
        assertNull(validatePassword("SafeDining#2026"))
        assertNotNull(validatePassword("short"))
    }

    @Test
    fun reviewDraftValidation() {
        val (errOk, price) = validateReviewDraft(
            DiningReviewDraft(5, 4, 3, "糖醋里脊非常香，份量也很足。", "13.5", "糖醋里脊"),
            maxImages = 3,
            newImageCount = 1,
        )
        assertNull(errOk)
        assertEquals(13.5, price!!, 1e-6)

        assertNotNull(validateReviewDraft(DiningReviewDraft(5, 5, 5, "太短")).first)
        assertNotNull(validateReviewDraft(DiningReviewDraft(6, 5, 5, "菜品很不错啊")).first)
        assertNotNull(validateReviewDraft(DiningReviewDraft(5, 5, 5, "菜品很不错啊", "999")).first)
        assertNotNull(validateReviewDraft(DiningReviewDraft(5, 5, 5, "菜品很不错啊", keepImageIds = listOf("1", "2")), maxImages = 3, newImageCount = 2).first)
    }

    @Test
    fun errorCodesMapToChineseCopy() {
        assertEquals("今日验证码发送已达上限，请明日再试", diningErrorMessage("SMTP_QUOTA_EXCEEDED"))
        assertEquals("你已评价过该档口，请直接编辑原评价", diningErrorMessage("DUPLICATE_REVIEW"))
        assertEquals("服务当前处于只读维护状态", diningErrorMessage("SERVICE_READ_ONLY"))
    }
}
