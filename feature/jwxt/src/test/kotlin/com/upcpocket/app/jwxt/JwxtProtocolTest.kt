package com.upcpocket.app.jwxt

import com.upcpocket.app.jwxt.data.JwxtException
import com.upcpocket.app.jwxt.data.JwxtFailure
import com.upcpocket.app.jwxt.data.JwxtProtocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 强智教务 8 大只读解析器单测：仅使用合成脱敏夹具，禁止包含任何真实学生信息。
 */
class JwxtProtocolTest {

    @Test
    fun parsesStudentProfileAndRejectsMissingStudentId() {
        val html = """
            <html><body>
            <table id="xjkpTable">
              <tr><td>院系：</td><td>计算机学院</td><td>专业：</td><td>软件工程</td></tr>
              <tr><td>学号：</td><td>2024000001</td><td>姓名：</td><td>测试同学</td></tr>
            </table>
            </body></html>
        """.trimIndent()
        val profile = JwxtProtocol.parseStudentProfile(html)
        assertEquals("2024000001", profile.studentId)
        assertEquals(4, profile.fields.size)

        val missingIdHtml = """<html><body><table id="xjkpTable"><tr><td>院系：</td><td>计算机学院</td></tr></table></body></html>"""
        val err = assertThrows(JwxtException::class.java) {
            JwxtProtocol.parseStudentProfile(missingIdHtml)
        }
        assertEquals(JwxtFailure.IDENTITY_MISSING, err.failure)
    }

    @Test
    fun parsesGradesQueryListOfficialSummaryAndDetailPopup() {
        val queryHtml = """
            <select name="kksj"><option value="">全部</option><option value="2025-2026-1" selected>2025-2026-1</option></select>
            <select name="xsfs"><option value="all" selected>显示全部成绩</option><option value="max">显示最好成绩</option></select>
        """.trimIndent()
        val (terms, modes) = JwxtProtocol.parseGradesQueryOptions(queryHtml)
        assertEquals(2, terms.size)
        assertEquals(2, modes.size)

        val listHtml = """
            <div>平均学分绩点：3.85 &nbsp; 学分绩：88.4</div>
            <table id="dataList">
              <tr>
                <th>序号</th><th>开课学期</th><th>课程编号</th><th>课程名称</th><th>成绩</th>
                <th>成绩标识</th><th>学分</th><th>总学时</th><th>课程绩点</th><th>补重学期</th>
                <th>考核方式</th><th>考试性质</th><th>课程属性</th><th>课程性质</th><th>通选课类别</th><th>计划内课程</th><th>操作</th>
              </tr>
              <tr>
                <td>1</td><td>2025-2026-1</td><td>CS101</td><td>合成程序设计</td><td>92</td>
                <td></td><td>3.0</td><td>48</td><td>4.2</td><td></td>
                <td>考试</td><td>正常考试</td><td>必修</td><td>学科基础</td><td></td><td>是</td>
                <td><a href="javascript:void(0)" onclick="openWin('/jsxsd/kscj/pscj_list.do?xs0101id=U1&jx0404id=J1&cj0708id=C1&zcj=92')">查看</a></td>
              </tr>
            </table>
        """.trimIndent()
        val grades = JwxtProtocol.parseGradesList(listHtml, terms, modes, "2025-2026-1", "all")
        assertEquals("3.85", grades.averageGpa)
        assertEquals("88.4", grades.creditWeightedScore)
        assertFalse(grades.isExplicitEmpty)
        assertEquals(1, grades.items.size)
        val item = grades.items.single()
        assertEquals("合成程序设计", item.courseName)
        assertNotNull(item.detailParams)
        assertEquals("U1", item.detailParams?.xs0101id)
        assertEquals("J1", item.detailParams?.jx0404id)

        val detailHtml = """
            <table id="dataList">
              <tr><th>平时成绩</th><th>平时成绩比例</th><th>期中成绩</th><th>期中成绩比例</th><th>期末成绩</th><th>期末成绩比例</th><th>总成绩</th></tr>
              <tr><td>95</td><td>30%</td><td></td><td></td><td>90</td><td>70%</td><td>92</td></tr>
            </table>
        """.trimIndent()
        val detail = JwxtProtocol.parseGradeDetail(detailHtml, "合成程序设计")
        assertFalse(detail.isExplicitEmpty)
        assertEquals("95", detail.items.single().usualScore)
        assertEquals("30%", detail.items.single().usualRatio)
        assertEquals("90", detail.items.single().finalScore)
    }

    @Test
    fun parsesExamsLevelDeferredAndMakeupStatusIncludingExplicitEmpty() {
        val examOptHtml = """
            <select id="xnxqid"><option value="2025-2026-1" selected>2025-2026-1</option></select>
            <select id="xqlb"><option value="">全部</option><option value="3" selected>期末</option></select>
        """.trimIndent()
        val (examTerms, examCats) = JwxtProtocol.parseExamQueryOptions(examOptHtml)
        assertEquals("2025-2026-1", examTerms.single().value)
        assertEquals(2, examCats.size)

        val emptyExamHtml = """
            <table id="dataList">
              <tr><th>校区</th><th>考试校区</th><th>场次</th><th>课程编号</th><th>课程名称</th><th>教师</th><th>考试时间</th><th>考场</th><th>座位号</th><th>准考证号</th><th>备注</th></tr>
              <tr><td colspan="11">未查询到数据</td></tr>
            </table>
        """.trimIndent()
        val emptyExams = JwxtProtocol.parseExamArrangements(emptyExamHtml)
        assertTrue(emptyExams.isExplicitEmpty)
        assertTrue(emptyExams.items.isEmpty())

        val inClassHtml = """
            <table id="dataList">
              <tr><th>学年学期</th><th>课程编号</th><th>课程名称</th><th>考试周次</th><th>星期</th><th>节次</th><th>监考/主考</th><th>教室</th><th>考试时间</th><th>类型</th><th>备注</th></tr>
              <tr><td>2025-2026-1</td><td>CS202</td><td>合成数据结构</td><td>16</td><td>三</td><td>1-2</td><td>张老师</td><td>讲堂群101</td><td>2025-12-20 08:30</td><td>提前期末考试</td><td></td></tr>
            </table>
        """.trimIndent()
        val inClass = JwxtProtocol.parseInClassExams(inClassHtml)
        assertEquals("合成数据结构", inClass.items.single().courseName)

        val levelHtml = """
            <table id="dataList">
              <tr><th>序号</th><th>考级课程（等级）</th><th>分数类成绩</th><th>等级类成绩</th><th>开始时间</th><th>结束时间</th><th>审核状态</th><th>笔试</th><th>机试</th><th>总成绩</th><th>非百分制成绩</th></tr>
              <tr><td>1</td><td>大学英语四级</td><td>560</td><td></td><td>2025-06-14</td><td>2025-06-14</td><td>通过</td><td>560</td><td></td><td>560</td><td></td></tr>
            </table>
        """.trimIndent()
        val levels = JwxtProtocol.parseLevelExams(levelHtml)
        assertEquals("大学英语四级", levels.items.single().examCourse)
        assertEquals("560", levels.items.single().totalScore)

        val makeup = JwxtProtocol.parseMakeupStatus("<html><body>提示：当前不在报名时间</body></html>")
        assertEquals("当前不在补考报名时间", makeup)
    }

    @Test
    fun parsesAcademicCompletionAndExecutionPlan() {
        val completionIndex = """
            <form>
              <select name="ndzydm"><option value="2024CS" selected>2024级软件工程</option></select>
              <input type="hidden" name="jx0301zxjhid" value="PLAN-01"/>
            </form>
        """.trimIndent()
        val (majorLabel, params) = JwxtProtocol.parseCompletionFormParams(completionIndex)
        assertEquals("2024级软件工程", majorLabel)
        assertEquals("2024CS", params["ndzydm"])
        assertEquals("PLAN-01", params["jx0301zxjhid"])

        val completionReportHtml = """
            <table>
              <tr><th>课程属性</th><th>要求学分</th><th>已修学分</th></tr>
              <tr><td>必修</td><td>90</td><td>60</td></tr>
            </table>
            <table>
              <tr><th>通识教育</th><th>要求学分</th><th>获得学分</th></tr>
              <tr><td>人文与社会</td><td>4</td><td>2</td></tr>
            </table>
            <table>
              <tr><th>课程编号</th><th>课程名称</th><th>学分</th><th>课程属性</th><th>课程性质</th><th>课程类型</th><th>备注</th></tr>
              <tr><td>GEN101</td><td>合成通识导论</td><td>2.0</td><td>选修</td><td>通识选修</td><td>人文与社会</td><td>已修</td></tr>
            </table>
        """.trimIndent()
        val report = JwxtProtocol.parseCompletionReport(completionReportHtml, majorLabel)
        assertFalse(report.isExplicitEmpty)
        assertEquals(3, report.sections.size)
        assertEquals("90", report.sections[0].summaryRows.single().requiredCredits)
        assertEquals("60", report.sections[0].summaryRows.single().earnedCredits)
        assertEquals("合成通识导论", report.sections[2].courseRows.single().courseName)

        val execHtml = """
            <table id="dataList">
              <tr><th>序号</th><th>开课学期</th><th>课程编号</th><th>课程名称</th><th>开课单位</th><th>学分</th><th>总学时</th><th>考核方式</th><th>课程性质</th><th>课程属性</th><th>是否考试</th></tr>
              <tr><td>1</td><td>2025-2026-1</td><td>CS301</td><td>编译原理（合成）</td><td>计算机学院</td><td>3.5</td><td>56</td><td>考试</td><td>专业必修</td><td>必修</td><td>是</td></tr>
            </table>
        """.trimIndent()
        val exec = JwxtProtocol.parseExecutionPlan(execHtml)
        assertEquals("编译原理（合成）", exec.items.single().courseName)
    }

    @Test
    fun parsesTermTimetableGridCourseListsAndTeachingCalendar() {
        val kbHtml = """
            <select id="xnxq01id"><option value="2025-2026-1" selected>2025-2026-1</option></select>
            <select id="zc"><option value="" selected>整学期</option><option value="1">第1周</option></select>
            <table id="timetable">
              <tr><th>节次</th><th>星期日</th><th>星期一</th><th>星期二</th><th>星期三</th><th>星期四</th><th>星期五</th><th>星期六</th></tr>
              <tr>
                <td>第一大节</td>
                <td></td>
                <td><div class="kbcontent1"><div class="item-box">合成操作系统实验<br/><font title="教师">王老师</font><br/><font title="周次(节次)">1-16(周)[01-02节]</font><br/><font title="教室">实验楼A201</font></div></div></td>
                <td></td><td></td><td></td><td></td><td></td>
              </tr>
            </table>
            <table id="dataTables">
              <tr><th>序号</th><th>上课班级</th><th>课程编号</th><th>课程名称</th><th>授课教师</th><th>排课/选课人数</th><th>课程性质</th><th>课程属性</th></tr>
              <tr><td>1</td><td>软工2401</td><td>PE101</td><td>体育项目（无课表）</td><td>李老师</td><td>30/30</td><td>必修</td><td>通识</td></tr>
            </table>
            <table id="dataTables2">
              <tr><th>序号</th><th>上课班级</th><th>课程编号</th><th>课程名称</th><th>授课教师</th><th>排课/选课人数</th><th>课程性质</th><th>课程属性</th></tr>
              <tr><td>1</td><td>软工2401</td><td>CS302</td><td>合成操作系统</td><td>王老师</td><td>60/60</td><td>必修</td><td>专业</td></tr>
            </table>
        """.trimIndent()
        val tt = JwxtProtocol.parseTermTimetable(kbHtml)
        assertEquals("2025-2026-1", tt.selectedTerm)
        assertEquals(7, tt.weekdayHeaders.size)
        val monBlocks = tt.gridRows.single().dayCells[1]
        assertEquals(1, monBlocks.size)
        assertTrue(monBlocks.single().isExperiment)
        assertEquals("实验楼A201", monBlocks.single().classroom)
        assertEquals("体育项目（无课表）", tt.unscheduledCourses.single().courseName)
        assertEquals("合成操作系统", tt.scheduledCourses.single().courseName)

        val calHtml = """
            <select id="xnxq01id"><option value="2025-2026-1" selected>2025-2026-1</option></select>
            <table id="kbtable">
              <tr><th>周次</th><th>日</th><th>一</th><th>二</th><th>三</th><th>四</th><th>五</th><th>六</th><th>备注</th></tr>
              <tr><td bgcolor="#FFDDAA">1</td><td>8月31日</td><td>1</td><td>2</td><td>3</td><td>4</td><td>5</td><td>9月6日</td><td>开学报到</td></tr>
            </table>
        """.trimIndent()
        val cal = JwxtProtocol.parseCalendar(calHtml)
        assertEquals("1", cal.rows.single().weekNumber)
        assertTrue(cal.rows.single().isCurrentWeek)
        assertEquals("开学报到", cal.rows.single().remark)
    }

    @Test
    fun parsesSelectionProgressAndClassroomAjaxGrid() {
        val selHtml = """
            <table id="dataList">
              <tr><th>序号</th><th>课程名称</th><th>课程编号</th><th>上课班级</th><th>教师</th><th>总学时</th><th>学分</th><th>课程属性</th><th>课程性质</th></tr>
              <tr><td>1</td><td>合成计算机网络</td><td>CS401</td><td>软工2401</td><td>赵老师</td><td>48</td><td>3.0</td><td>必修</td><td>专业</td></tr>
            </table>
        """.trimIndent()
        assertEquals("合成计算机网络", JwxtProtocol.parseCourseSelections(selHtml).items.single().courseName)

        val preHtml = """
            <table id="dataList">
              <tr><th>序号</th><th>课程组</th><th>学分要求</th><th>课程编号</th><th>课程名称</th><th>开课单位</th><th>已选人数</th><th>总学时</th><th>学分</th></tr>
              <tr><td>1</td><td>通识核心</td><td>2.0</td><td>GEN201</td><td>合成科学史</td><td>文法学院</td><td>45</td><td>32</td><td>2.0</td></tr>
            </table>
        """.trimIndent()
        assertEquals("合成科学史", JwxtProtocol.parsePreSelections(preHtml).items.single().courseName)

        val progressHtml = """
            <table id="dataList">
              <tr><th>序号</th><th>课程编号</th><th>课程名称</th><th>上课人数</th><th>总学时</th><th>开课单位</th><th>教师</th><th>上课班级</th><th>分组名称</th></tr>
              <tr><td>1</td><td>CS401</td><td>合成计算机网络</td><td>60</td><td>48</td><td>计算机学院</td><td>赵老师</td><td>软工2401</td><td>1班</td></tr>
            </table>
        """.trimIndent()
        assertEquals("60", JwxtProtocol.parseTeachingProgress(progressHtml).items.single().studentCount)

        val buildings = JwxtProtocol.parseBuildingsAjaxJson("""[{"dm":"B01","dmmc":"讲堂群"},{"dm":"B02","dmmc":"南教"}]""")
        assertEquals(2, buildings.size)
        assertEquals("讲堂群", buildings.first().label)
        assertEquals(12, JwxtProtocol.parseInitJcJson("""{"mtdjs":12,"success":true}"""))

        val roomGridHtml = """
            <table id="timetable">
              <tr><th>教室</th><th>星期一</th><th>星期二</th><th>星期三</th><th>星期四</th><th>星期五</th><th>星期六</th><th>星期日</th></tr>
              <tr>
                <td>南教101</td>
                <td><div class="kbcontent1">合成高等数学<br/><font title="教师">陈老师</font></div></td>
                <td></td><td></td><td></td><td></td><td></td><td></td>
              </tr>
            </table>
        """.trimIndent()
        val roomGrid = JwxtProtocol.parseClassroomGrid(roomGridHtml)
        assertEquals("星期一", roomGrid.weekdayHeaders.first())
        assertEquals("南教101", roomGrid.rows.single().roomName)
        assertEquals("合成高等数学", roomGrid.rows.single().dayCells.first().single().courseName)
    }

    @Test
    fun parsesProfileSubtablesNoticesAndRejectsCasStubOrMalformedInput() {
        val gradHtml = """
            <table id="dataList">
              <tr><th>序号</th><th>学年学期</th><th>课程体系</th><th>课程</th><th>总成绩</th><th>课程属性</th><th>课程性质</th><th>学分</th></tr>
              <tr><td>1</td><td>2025-2026-1</td><td>专业主干</td><td>合成毕业设计</td><td>90</td><td>必修</td><td>实践</td><td>8.0</td></tr>
            </table>
        """.trimIndent()
        assertEquals("合成毕业设计", JwxtProtocol.parseGraduationCourses(gradHtml).items.single().courseName)

        val warnHtml = """
            <table id="dataList">
              <tr><th>序号</th><th>预警学期</th><th>名称</th><th>条件</th><th>处理结果</th><th>提示信息</th><th>对象名称</th><th>实际值</th></tr>
              <tr><td colspan="8">未查询到数据</td></tr>
            </table>
        """.trimIndent()
        assertTrue(JwxtProtocol.parseAcademicWarnings(warnHtml).isExplicitEmpty)

        val ydHtml = """
            <table id="dataList">
              <tr><th>序号</th><th>原班级</th><th>原学籍</th><th>新院系</th><th>新专业</th><th>新班级</th><th>新学籍</th><th>异动类别</th><th>终审状态</th></tr>
              <tr><td colspan="9">未查询到数据</td></tr>
            </table>
        """.trimIndent()
        assertTrue(JwxtProtocol.parseStatusChanges(ydHtml).isExplicitEmpty)

        val noticeHtml = """
            <div>共 2 页</div>
            <table id="dataList">
              <tr><th>序号</th><th>标题</th><th>类别</th><th>发送人</th><th>发送时间</th><th>状态</th></tr>
              <tr><td>1</td><td>合成选课通知</td><td>教务公告</td><td>教务处</td><td>2026-12-01</td><td>未读</td></tr>
            </table>
        """.trimIndent()
        val paged = JwxtProtocol.parseAnnouncements(noticeHtml, 1)
        assertEquals("合成选课通知", paged.items.single().title)
        assertTrue(paged.hasMore)

        val casStub = """<html><script>window.location.href="https://cas.upc.edu.cn/cas/login";</script></html>"""
        val expiredErr = assertThrows(JwxtException::class.java) {
            JwxtProtocol.parseGradesList(casStub, emptyList(), emptyList(), "", "all")
        }
        assertEquals(JwxtFailure.SESSION_EXPIRED, expiredErr.failure)

        val malformedErr = assertThrows(JwxtException::class.java) {
            JwxtProtocol.parseExamArrangements("<html><body>unexpected layout</body></html>")
        }
        assertEquals(JwxtFailure.PROTOCOL_ERROR, malformedErr.failure)

        val badJson = assertThrows(JwxtException::class.java) {
            JwxtProtocol.parseBuildingsAjaxJson("{broken")
        }
        assertEquals(JwxtFailure.PROTOCOL_ERROR, badJson.failure)
    }

    @Test
    fun parsesStudentProfileInlineCellWithBlankHeaderAndPhotoRowspan() {
        val html = """
            <html><body>
            <table id="xjkpTable">
              <tr><td></td><td></td><td></td><td></td><td></td><td></td><td></td><td></td></tr>
              <tr><td colspan="8">普通高等教育学籍卡片</td></tr>
              <tr>
                <td colspan="2">院系：计算机学院</td>
                <td colspan="2">专业：软件工程</td>
                <td>学制：4</td>
                <td>班级：合成2401</td>
                <td colspan="2">学号：2024000001</td>
              </tr>
              <tr>
                <td>姓名</td><td>测试同学</td>
                <td>性别</td><td>男</td>
                <td>出生日期</td><td>2005年01月01日</td>
                <td colspan="2" rowspan="5"><img src="data:image/png;base64,AAA"/></td>
              </tr>
              <tr>
                <td>学 籍 号</td><td></td>
                <td>政治面貌</td><td>共青团员</td>
                <td>入学日期</td><td>2024年09月01日</td>
              </tr>
            </table>
            </body></html>
        """.trimIndent()
        val profile = JwxtProtocol.parseStudentProfile(html)
        assertEquals("2024000001", profile.studentId)
        assertTrue(profile.fields.any { it.first == "院系" && it.second == "计算机学院" })
        assertTrue(profile.fields.any { it.first == "姓名" && it.second == "测试同学" })
        assertTrue(profile.fields.any { it.first == "政治面貌" && it.second == "共青团员" })
    }

    @Test
    fun parsesGradeDetailLinkInsideScoreColumnAndRequiredAverageCreditScore() {
        val html = """
            <html><body>
            <div>所修门数:2 &nbsp; 所修总学分:6.0 &nbsp; 平均学分绩点:3.90 &nbsp; 平均成绩:90.5 &nbsp; 必修平均学分绩 89.25</div>
            <table id="dataList" class="layui-table">
              <tr><th>序号</th><th>开课学期</th><th>课程编号</th><th>课程名称</th><th>成绩</th><th>成绩标识</th><th>学分</th><th>总学时</th><th>课程绩点</th><th>补重学期</th><th>考核方式</th><th>考试性质</th><th>课程属性</th><th>课程性质</th><th>通选课类别</th><th>计划内课程</th><th>操作</th></tr>
              <tr>
                <td>1</td><td>2025-2026-1</td><td>CS101</td><td>合成数据结构</td>
                <td><a href="javascript:JsMod('/jsxsd/kscj/pscj_list.do?xs0101id=S001&jx0404id=J001&cj0708id=C001&zcj=92',700,500)">92</a></td>
                <td></td><td>3.0</td><td>48</td><td>4.1</td><td></td><td>考试</td><td>正常考试</td><td>必修</td><td>学科基础</td><td></td><td>是</td><td></td>
              </tr>
            </table>
            </body></html>
        """.trimIndent()
        val res = JwxtProtocol.parseGradesList(html, emptyList(), emptyList(), "", "all")
        assertEquals("3.90", res.averageGpa)
        assertEquals("89.25", res.creditWeightedScore)
        val detail = res.items.single().detailParams
        assertNotNull(detail)
        assertEquals("S001", detail?.xs0101id)
        assertEquals("J001", detail?.jx0404id)
    }

    @Test
    fun parsesLayuiTablesWithoutDataListIdWhenPrecededByScriptContainingTableLiteral() {
        val scriptNoise = """<script>var tpl = "<table class='tmp'><tr><td>";</script>"""
        val deferredHtml = """
            <html><head>$scriptNoise</head><body>
            <table class="layui-table">
              <tr><th>序号</th><th>学年学期</th><th>课程编号</th><th>课程名称</th><th>学时</th><th>学分</th><th>考试方式</th><th>成绩标识</th><th>缓考原因</th><th>审核状态</th><th>申请时间</th><th>操作</th></tr>
              <tr><td colspan="12">未查询到数据</td></tr>
            </table>
            </body></html>
        """.trimIndent()
        val deferred = JwxtProtocol.parseDeferredExams(deferredHtml)
        assertTrue(deferred.isExplicitEmpty)
        assertTrue(deferred.items.isEmpty())

        val warnHtml = """
            <html><head>$scriptNoise</head><body>
            <table class="layui-table">
              <tr><th>序号</th><th>预警学期</th><th>预警名称</th><th>预警条件</th><th>处理结果</th><th>提示信息</th><th>对象名称</th><th>实际值</th></tr>
              <tr><td colspan="8">未查询到数据</td></tr>
            </table>
            </body></html>
        """.trimIndent()
        val warnings = JwxtProtocol.parseAcademicWarnings(warnHtml)
        assertTrue(warnings.isExplicitEmpty)

        val changeHtml = """
            <html><head>$scriptNoise</head><body>
            <table class="layui-table">
              <tr><th>详情</th><th>原班级</th><th>原学籍</th><th>原在校</th><th>新院系</th><th>新专业</th><th>新班级</th><th>新学籍</th><th>新状态</th><th>新在校</th><th>异动类别</th><th>终审状态</th><th>操作</th></tr>
              <tr><td>查看</td><td>合成2401</td><td>注册学籍</td><td>在校</td><td>计算机学院</td><td>计算机科学与技术</td><td>计科2402</td><td>注册学籍</td><td>正常</td><td>在校</td><td>转专业</td><td>已通过</td><td></td></tr>
            </table>
            </body></html>
        """.trimIndent()
        val changes = JwxtProtocol.parseStatusChanges(changeHtml)
        assertFalse(changes.isExplicitEmpty)
        assertEquals("转专业", changes.items.single().changeType)
        assertEquals("计科2402", changes.items.single().newClass)
    }

    @Test
    fun parsesTimetableBlockWhenKbcontentContainsQrItemBoxAndSiblingCourseHtml() {
        val html = """
            <html><body>
            <table id="timetable">
              <tr><th></th><th>星期日</th><th>星期一</th><th>星期二</th><th>星期三</th><th>星期四</th><th>星期五</th><th>星期六</th></tr>
              <tr>
                <td>第一二节</td>
                <td></td>
                <td><div id="SLOT-1-1" class="kbcontent1"><div class="item-box" style="display:none"><img src="/jsxsd/jsxx/ewmck?id=0000"/></div><br/>合成数值分析<br/><font title="教师">张老师</font><br/><font title="周次(节次)">1-16(周)[01-02节]</font><br/><font title="教室">讲堂101</font></div></td>
                <td></td><td></td><td></td><td></td><td></td>
              </tr>
            </table>
            </body></html>
        """.trimIndent()
        val tt = JwxtProtocol.parseTermTimetable(html)
        assertFalse(tt.isExplicitEmpty)
        val mondayBlocks = tt.gridRows.single().dayCells[1]
        assertEquals(1, mondayBlocks.size)
        assertEquals("合成数值分析", mondayBlocks.single().courseName)
        assertEquals("张老师", mondayBlocks.single().teacher)
        assertEquals("讲堂101", mondayBlocks.single().classroom)
    }
}
