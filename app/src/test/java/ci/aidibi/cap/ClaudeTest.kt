package ci.aidibi.cap

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ClaudeTest {
    private fun res(name: String): String = javaClass.getResource("/claude/$name")!!.readText()

    private val scenario = Scenario(
        "projeteur", "طلب من المكتب الفني", "le projeteur du bureau d'études", "المصمّم في المكتب الفني",
        "Bonjour, vous m'avez appelé ?", "اطلب منه المقطع الطولي قبل الجمعة.", 3
    )
    private val lesson = Lesson(
        1, 14, Section.WORK, "أحتاج إلى", "شرح", emptyList(), Line(Markup.parse("J'ai besoin de …"), "أحتاج إلى …"),
        listOf(Line(Markup.parse("J'ai besoin du levé."), "أحتاج إلى الرفع.")), Trap("je besoin", "j'ai besoin", "ملاحظة"),
        "الخلاصة", "قل إنك تحتاج إلى المخطط.", Markup.parse("J'ai besoin du plan."), "avoir besoin de + nom ou infinitif"
    )
    private val history = listOf(Turn(false, "Bonjour, vous m'avez appelé ?"), Turn(true, "oui je besoin le profil en long"))

    // The seven tests of the plan (the seventh, teacherRoundTrip, is in TeacherTest).

    @Test fun bilanKeepsThreeAndSeparatesUnsure() { val b = ClaudeParse.bilan(res("bilan_five_points.txt")); assertEquals(3, b.points.size); assertEquals(listOf("les levés ?"), b.unsure) }
    @Test fun replyInsideProseStillParses() { assertEquals("D'accord.", ClaudeParse.reply("Voici: {\"fr\":\"D'accord.\",\"ar\":\"حسناً.\"} merci").fr) }
    @Test fun brokenJsonGivesArabicMessage() { assertThrows(ApiError::class.java) { ClaudeParse.phrases("no json") } }
    @Test fun expiredKey() { assertTrue(ClaudeParse.error(401, "{}").userMessageAr.contains("مفتاح Claude")) }
    @Test fun noCredit() { assertTrue(ClaudeParse.error(429, "{}").userMessageAr.contains("الرصيد")) }
    @Test fun everyPromptCarriesTheTeacherFile() { assertTrue(Prompts.system(TeacherJson.DEFAULT, "talk").contains(TeacherJson.DEFAULT.rulesAr)) }

    // Parsing

    @Test fun bilanKeepsTheFirstThreeInOrder() {
        val b = ClaudeParse.bilan(res("bilan_five_points.txt"))
        assertEquals(
            listOf("je besoin le profil en long avant vendredi", "tu dois transmettre moi le fichier", "hier nous finir le remblai"),
            b.points.map { it.saidFr }
        )
        assertEquals("J'ai besoin du profil en long avant vendredi.", b.points[0].betterFr)
        assertEquals("ضمير المفعول me يأتي قبل الفعل لا بعده.", b.points[1].whyAr)
        assertEquals(3, b.chunks.size)
        assertEquals(Phrase("On le vérifie ensemble samedi matin.", "نتحقّق منه معاً صباح السبت."), b.chunks[1])
    }

    @Test fun pointsMissingAFieldOrUnchangedAreDropped() {
        val raw = """{"points": [
            {"said": "je besoin", "better": "J'ai besoin.", "why": " "},
            {"said": "nous finir", "better": "Nous avons fini.", "why": "الماضي المركّب."},
            {"said": "Je suis arrivé.", "better": "Je suis arrivé.", "why": "لا شيء."},
            {"said": "je suis arrivé", "better": "Je suis arrivé.", "why": "لا شيء."},
            {"better": "Tu dois me l'envoyer.", "why": "الضمير قبل الفعل."},
            {"said": "la réunion reporté demain", "better": "La réunion est reportée à demain.", "why": "reporter à."},
            {"said": "il faut transmettre moi", "better": "Il faut me transmettre.", "why": "الضمير قبل الفعل."},
            {"said": "je besoin du plan", "better": "J'ai besoin du plan.", "why": "الجملة تحتاج فعلاً."}
          ],
          "chunks": [{"fr": "On le vérifie ensemble."}, {"fr": "C'est urgent.", "ar": "إنه عاجل."}, "x"],
          "unsure": ["", "  ", "le PK ?", 3]}"""
        val b = ClaudeParse.bilan(raw)
        assertEquals(listOf("nous finir", "la réunion reporté demain", "il faut transmettre moi"), b.points.map { it.saidFr })
        assertEquals(listOf(Phrase("C'est urgent.", "إنه عاجل.")), b.chunks)
        assertEquals(listOf("le PK ?"), b.unsure)
    }

    @Test fun bilanErrorLinesIsAWholeCountWithinHisLines() {
        assertEquals(4, ClaudeParse.bilan("""{"points": [], "errorLines": 4}""").errorLines)
        assertEquals(4, ClaudeParse.bilan("""Voilà : {"errorLines": 4.0}""", 6).errorLines)
        assertEquals(6, ClaudeParse.bilan("""{"errorLines": 9}""", 6).errorLines) // more than his lines
        assertEquals(0, ClaudeParse.bilan("""{"errorLines": 0}""", 6).errorLines)
    }

    /** Item 13: each sure point is a line with an error, so the count is never below them. */
    @Test fun bilanErrorLinesAreAtLeastItsPoints() {
        val two = """{"points": [{"said": "je besoin", "better": "j'ai besoin", "why": "الفعل ناقص"}, {"said": "transmettre moi", "better": "me transmettre", "why": "الضمير قبل الفعل"}], "errorLines": 0}"""
        assertEquals(2, ClaudeParse.bilan(two, 6).errorLines)
        assertEquals(1, ClaudeParse.bilan(two, 1).errorLines) // never more than his lines
        assertEquals(-1, ClaudeParse.bilan(two.replace(", \"errorLines\": 0", ""), 6).errorLines) // no count stays no count
    }

    @Test fun bilanErrorLinesMissingOrInvalidIsMinusOne() {
        assertEquals(-1, ClaudeParse.bilan(res("bilan_five_points.txt")).errorLines) // missing
        for (v in listOf("-2", "2.5", "null", "\"beaucoup\"", "true", "[3]")) {
            assertEquals(v, -1, ClaudeParse.bilan("""{"errorLines": $v}""", 6).errorLines)
        }
    }

    @Test fun bilanPromptAsksForErrorLines() {
        assertTrue(Prompts.system(TeacherJson.DEFAULT, Prompts.BILAN).contains("\"errorLines\":0"))
    }

    @Test fun emptyBilanIsNoCorrection() {
        assertEquals(Bilan(emptyList(), emptyList(), emptyList()), ClaudeParse.bilan("{}"))
        assertEquals(Bilan(emptyList(), emptyList(), emptyList()), ClaudeParse.bilan("""{"points": "none", "chunks": null}"""))
    }

    @Test fun phrasesKeepAtMostFive() {
        val six = (1..6).joinToString(",", "{\"phrases\": [", "]}") { """{"fr": "Phrase $it.", "ar": "جملة $it."}""" }
        assertEquals((1..5).map { "Phrase $it." }, ClaudeParse.phrases(six).map { it.fr })
        val three = (1..3).joinToString(",", "Voici :\n{\"phrases\": [", "]}") { """{"fr": "Phrase $it.", "ar": "جملة $it."}""" }
        assertEquals(listOf(Phrase("Phrase 1.", "جملة 1."), Phrase("Phrase 2.", "جملة 2."), Phrase("Phrase 3.", "جملة 3.")), ClaudeParse.phrases(three))
    }

    @Test fun replyWithoutArabicKeepsTheFrench() {
        assertEquals(Reply("Oui, c'est ça.", ""), ClaudeParse.reply("{\"fr\": \" Oui, c'est ça. \"}"))
    }

    @Test fun raconteKeepsBetterAndThreePoints() {
        val raw = """{"better": " Ce matin, nous avons fait le décapage. ", "points": [
            {"said": "nous faire le décapage", "better": "Nous avons fait le décapage.", "why": "الماضي المركّب."},
            {"said": "je besoin le camion", "better": "J'ai besoin du camion.", "why": "الجملة تحتاج فعلاً."},
            {"said": "le chauffeur parti", "better": "Le chauffeur est parti.", "why": "partir يأخذ être."},
            {"said": "dire moi", "better": "Dis-moi.", "why": "الأمر."}]}"""
        val r = ClaudeParse.raconte(raw)
        assertEquals("Ce matin, nous avons fait le décapage.", r.betterFr)
        assertEquals(listOf("nous faire le décapage", "je besoin le camion", "le chauffeur parti"), r.points.map { it.saidFr })
        assertEquals(emptyList<String>(), r.unsure)
    }

    /** R27: what Claude is not sure of in the evening story goes to «للتحقق», never among the corrections. */
    @Test fun raconteKeepsThreeAndSeparatesUnsure() {
        val r = ClaudeParse.raconte(res("raconte_four_points.txt"))
        assertTrue(r.betterFr.startsWith("Ce matin, nous avons fait le décapage au PK 12."))
        assertEquals(3, r.points.size)
        assertEquals(listOf("nous faire le décapage", "je besoin le camion", "le chauffeur parti"), r.points.map { it.saidFr })
        assertEquals(listOf("le PK 12 ?", "la carrière ou le chantier ?"), r.unsure)
        assertEquals(listOf("le PK ?"), ClaudeParse.raconte("{\"better\": \"Bien.\", \"unsure\": [\"\", \"le PK ?\", 3]}").unsure)
    }

    @Test fun unusableAnswersSayItInArabic() {
        val calls = listOf<() -> Any>(
            { ClaudeParse.phrases("no json") },
            { ClaudeParse.phrases("{\"phrases\": []}") },
            { ClaudeParse.phrases("{\"phrases\": [{\"fr\": \"Oui.\"}]}") },
            { ClaudeParse.reply("{\"ar\": \"حسناً.\"}") },
            { ClaudeParse.reply("{\"fr\": \"Je vous écoute\"") },
            { ClaudeParse.raconte("{\"points\": []}") },
            { ClaudeParse.bilan("Désolé, je ne peux pas.") },
        )
        for (call in calls) {
            val e = assertThrows(ApiError::class.java) { call() }
            assertEquals(Txt.CLAUDE_BAD_ANSWER, e.userMessageAr)
        }
    }

    /** Focus 5: whatever comes back, a parser returns or throws ApiError, never anything else. */
    @Test fun parsersNeverCrash() {
        val bodies = listOf(
            "", "no json", "{", "}{", "{\"fr\":", "[1, 2]", "[{\"fr\": \"a\", \"ar\": \"b\"}]", "{\"points\": \"x\"}",
            "<html>{oops}</html>", "{\"fr\": null}", "{\"fr\": 42}", "{\"phrases\": [null, 1, \"x\", {}]}",
            "{\"points\": [null, 1, {\"said\": 2, \"better\": [], \"why\": {}}], \"unsure\": {}}", "{\"better\": {\"a\": 1}}",
        )
        val parsers = listOf<(String) -> Any>(ClaudeParse::phrases, ClaudeParse::reply, ClaudeParse::bilan, ClaudeParse::raconte)
        for (body in bodies) for (parse in parsers) {
            try {
                parse(body)
            } catch (e: ApiError) {
                assertTrue(body, e.userMessageAr.isNotBlank())
            }
        }
    }

    @Test fun answerTextJoinsTextBlocks() {
        assertEquals(Reply("D'accord, je vous écoute.", "حسناً، أنا أسمعك."), ClaudeParse.reply(ClaudeParse.text(res("answer_ok.json"))))
    }

    @Test fun answerWithoutContentIsAnError() {
        for (body in listOf("<html>", "{}", "{\"content\": 3}")) {
            val e = assertThrows(ApiError::class.java) { ClaudeParse.text(body) }
            assertEquals(Txt.CLAUDE_BAD_ANSWER, e.userMessageAr)
        }
        assertEquals("", ClaudeParse.text("{\"content\": [{\"type\": \"thinking\", \"thinking\": \"…\"}]}"))
    }

    // Errors (Focus 2: the message names the key)

    @Test fun otherErrorsSpeakArabic() {
        assertTrue(ClaudeParse.error(403, "").userMessageAr.contains("مفتاح Claude"))
        assertEquals(Txt.CLAUDE_BAD_KEY, ClaudeParse.error(401, "{}").userMessageAr)
        assertTrue(ClaudeParse.error(429, "").userMessageAr.contains("حاول بعد قليل"))
        assertTrue(ClaudeParse.error(429, "").userMessageAr.contains("مفتاح Claude"))
        assertEquals(Txt.CLAUDE_NO_CREDIT, ClaudeParse.error(400, res("no_credit.json")).userMessageAr)
        assertTrue(Txt.CLAUDE_NO_CREDIT.startsWith("نفد رصيد Claude"))
        assertEquals(Txt.CLAUDE_BUSY, ClaudeParse.error(529, "{\"type\":\"error\",\"error\":{\"type\":\"overloaded_error\"}}").userMessageAr)
        assertEquals(Txt.CLAUDE_BUSY, ClaudeParse.error(503, "<html>").userMessageAr)
        assertEquals(Txt.CLAUDE_BUSY, ClaudeParse.error(500, "").userMessageAr)
        assertEquals("${Txt.CLAUDE_ERROR} 404", ClaudeParse.error(404, "{}").userMessageAr)
        assertEquals("${Txt.CLAUDE_ERROR} 400", ClaudeParse.error(400, "{\"error\":{\"message\":\"max_tokens: too large\"}}").userMessageAr)
    }

    @Test fun missingOrBrokenKeyNamesClaude() {
        for (key in listOf("", "   ", "sk-ant-مفتاح", "sk-ant-abc\ndef")) {
            val e = assertThrows(ApiError::class.java) { ClaudeReq.headers(key) }
            assertTrue(key, e.userMessageAr.contains("مفتاح Claude"))
        }
        assertEquals(Txt.CLAUDE_NO_KEY, assertThrows(ApiError::class.java) { ClaudeReq.headers(" ") }.userMessageAr)
        assertEquals(
            mapOf("x-api-key" to "sk-ant-abc", "anthropic-version" to "2023-06-01", "content-type" to "application/json"),
            ClaudeReq.headers(" sk-ant-abc\n")
        )
    }

    @Test fun requestBodyAsTheApiWants() {
        val o = JSONObject(ClaudeReq.body("SYS", "Bonjour"))
        assertEquals("claude-sonnet-5-5", o.getString("model"))
        assertEquals(8000, o.getInt("max_tokens"))
        assertEquals("adaptive", o.getJSONObject("thinking").getString("type"))
        assertEquals("medium", o.getJSONObject("output_config").getString("effort"))
        assertEquals("SYS", o.getString("system"))
        assertEquals(1, o.getJSONArray("messages").length())
        val m = o.getJSONArray("messages").getJSONObject(0)
        assertEquals("user", m.getString("role"))
        assertEquals("Bonjour", m.getString("content"))
    }

    @Test fun aLiveAnswerThinksNothingUpFront() {
        val o = JSONObject(ClaudeReq.body("SYS", "Bonjour", Think.LIVE))
        assertEquals("between_tools", o.getJSONObject("thinking").getString("type"))
        assertEquals(1, o.getJSONObject("thinking").length()) // the API refuses any other field with it
        assertEquals("low", o.getJSONObject("output_config").getString("effort"))
    }

    // cut and unreadable answers

    private class FakeClaude(vararg answers: Resp) : Http() {
        private val left = ArrayDeque(answers.toList())
        val bodies = mutableListOf<JSONObject>()
        override fun post(url: String, headers: Map<String, String>, body: String): Resp {
            bodies.add(JSONObject(body))
            return left.removeFirst()
        }
    }

    private fun said(text: String, stop: String = "end_turn") = Resp(
        200,
        JSONObject().put("stop_reason", stop).put(
            "content",
            org.json.JSONArray()
                .put(JSONObject().put("type", "thinking").put("thinking", "").put("signature", "x"))
                .put(JSONObject().put("type", "text").put("text", text)),
        ).toString(),
    )

    private val story = "{\"better\":\"Je suis allé au chantier.\",\"points\":[],\"unsure\":[]}"

    @Test fun aCutAnswerIsAskedForOnceMoreWithMoreRoom() {
        val http = FakeClaude(said("{\"better\":\"Je suis", "max_tokens"), said(story))
        val bad = mutableListOf<String>()
        val c = Claude("sk-ant-abc", TeacherJson.DEFAULT, http, deepHttp = http, onBad = { task, _, _ -> bad.add(task) })
        assertEquals("Je suis allé au chantier.", c.raconte("je allé chantier").betterFr)
        assertEquals(listOf(8000, 16000), http.bodies.map { it.getInt("max_tokens") })
        assertTrue(bad.isEmpty())
    }

    @Test fun anAnswerCutTwiceSaysSoAndIsKeptForTheReview() {
        val http = FakeClaude(said("", "max_tokens"), said("{\"better\":\"Je", "max_tokens"))
        val bad = mutableListOf<Triple<String, String, String>>()
        val c = Claude("sk-ant-abc", TeacherJson.DEFAULT, http, deepHttp = http, onBad = { a, b, t -> bad.add(Triple(a, b, t)) })
        val e = assertThrows(ApiError::class.java) { c.raconte("je allé chantier") }
        assertEquals(Txt.CLAUDE_CUT, e.userMessageAr)
        assertEquals(listOf(Triple("raconte", "max_tokens", "{\"better\":\"Je")), bad)
    }

    @Test fun aRefusalOrARefusedKeyIsNotAskedAgain() {
        for (r in listOf(said("", "refusal"), Resp(401, "{}"))) {
            val http = FakeClaude(r)
            val c = Claude("sk-ant-abc", TeacherJson.DEFAULT, http, deepHttp = http)
            assertThrows(ApiError::class.java) { c.raconte("x") }
            assertEquals(1, http.bodies.size)
        }
    }

    @Test fun keyProbeIsOneTokenWithTheAppsModel() {
        val o = JSONObject(ClaudeReq.probe())
        assertEquals(ClaudeReq.MODEL, o.getString("model"))
        assertEquals(1, o.getInt("max_tokens"))
        assertEquals(1, o.getJSONArray("messages").length())
    }

    // Prompts

    @Test fun systemPromptHoldsTheWholeTeacherFileAndTheTask() {
        val t = TeacherJson.DEFAULT.copy(note = Note(LocalDate.of(2026, 12, 27), "ركّز هذا الأسبوع على الماضي."))
        val shapes = mapOf("monjour" to "\"phrases\"", "talk" to "\"fr\"", "sos" to "\"fr\"", "bilan" to "\"unsure\"", "raconte" to "\"better\"", "check" to "\"verdict\"", "explain" to "\"parts\"")
        for ((task, shape) in shapes) {
            val s = Prompts.system(t, task)
            assertTrue(task, s.contains(TeacherJson.write(t)))
            assertTrue(task, s.contains(t.rulesAr))
            assertTrue(task, s.contains(shape))
        }
        assertEquals(7, shapes.keys.map { Prompts.system(t, it) }.toSet().size)
    }

    @Test fun talkPromptGivesRoleLessonAndTranscript() {
        val p = Prompts.talk(scenario, lesson, history)
        for (part in listOf(scenario.roleFr, scenario.goalAr, scenario.openingFr, lesson.ruleFr, lesson.templateFr)) assertTrue(part, p.contains(part))
        assertTrue(p.contains("Lui: Bonjour, vous m'avez appelé ?\nMoi: oui je besoin le profil en long"))
        assertTrue(p.contains("Pressure: 3"))
        val plain = Prompts.talk(scenario.copy(pressure = 7), null, emptyList())
        assertTrue(plain.contains(scenario.openingFr))
        assertTrue(plain.contains("Pressure: 3"))
    }

    @Test fun otherPromptsCarryWhatHeSaid() {
        assertTrue(Prompts.monJour("عندي اجتماع مع الرقابة الساعة تسعة").contains("عندي اجتماع مع الرقابة الساعة تسعة"))
        val sos = Prompts.sos("بدي قلّه إنه الملف جاهز", scenario)
        assertTrue(sos.contains("بدي قلّه إنه الملف جاهز"))
        assertTrue(sos.contains(scenario.roleFr))
        assertTrue(sos.contains(scenario.openingFr))
        val bilan = Prompts.bilan(history, lesson)
        assertTrue(bilan.contains("Moi: oui je besoin le profil en long"))
        assertTrue(bilan.contains(lesson.ruleFr))
        assertTrue(Prompts.raconte("aujourd'hui nous faire le décapage").contains("aujourd'hui nous faire le décapage"))
    }

    /** R28: the SOS sentence answers the last line said, so the prompt carries the conversation. */
    @Test fun sosPromptSeesTheConversation() {
        val talk = history + Turn(false, "Pour quand vous en avez besoin ?")
        val p = Prompts.sos("بدي ياه قبل الجمعة", scenario, talk)
        assertTrue(p.contains("Lui: Bonjour, vous m'avez appelé ?\nMoi: oui je besoin le profil en long\nLui: Pour quand vous en avez besoin ?\n>>>"))
        assertTrue(p.indexOf("Pour quand vous en avez besoin ?") < p.indexOf("بدي ياه قبل الجمعة"))
        assertTrue(Prompts.system(TeacherJson.DEFAULT, Prompts.SOS).contains("last line said"))
    }

    @Test fun raconteAsksForUnsure() {
        assertTrue(Prompts.system(TeacherJson.DEFAULT, Prompts.RACONTE).contains("\"unsure\":[\"…\"]"))
    }

    /** Review fix 2: the talk lasts its 10 minutes; reaching the goal leads to the next point, not to a goodbye. */
    @Test fun talkKeepsGoing() {
        val p = Prompts.system(TeacherJson.DEFAULT, Prompts.TALK)
        assertFalse(p.contains("close in one short sentence"))
        assertFalse(p.contains("natural end"))
        assertTrue(p.contains("When his goal is reached, do not end the talk: move to the next natural point of the same work situation"))
    }

    /** Review fix 1: a «للتحقق» line can be settled from the weekly report alone. */
    @Test fun unsureIsASelfContainedFrenchLine() {
        for (task in listOf(Prompts.BILAN, Prompts.RACONTE)) {
            val p = Prompts.system(TeacherJson.DEFAULT, task)
            assertTrue(task, p.contains("one self-contained line, written in French"))
            assertTrue(task, p.contains("his exact words in « », then → and the candidate correct form in « », then ? and the doubt in a few words"))
            assertTrue(task, p.contains("«on a fini les levés hier» → «on a fini les relevés hier» ? levé ou relevé, peut-être la reconnaissance vocale."))
            assertFalse(task, p.contains("\"les levés ?\"") || p.contains("\"le PK 12 ?\""))
        }
    }

    @Test fun aTurnStaysOnOneLine() {
        assertTrue(Prompts.bilan(listOf(Turn(true, "oui\nje besoin\r\n le plan")), null).contains("Moi: oui je besoin le plan\n"))
    }

    // the grammar he has been taught

    @Test fun everyRequestSaysWhatHeHasBeenTaught() {
        val g = Prompts.grammar(listOf(lesson, lesson.copy(id = 3, ruleFr = "passé composé"), lesson.copy(id = 112, ruleFr = "passif")), setOf(1), 3)
        assertTrue(g, Regex("Taught:\\n- lesson 1: avoir besoin.*\\nToday:\\n- lesson 3: passé composé\\nNot taught yet:\\n- lesson 112: passif", RegexOption.DOT_MATCHES_ALL).containsMatchIn(g))
        assertTrue(Prompts.system(TeacherJson.DEFAULT, "talk", g).contains(g))
        assertFalse(Prompts.system(TeacherJson.DEFAULT, "talk").contains("Grammar he has been taught"))
    }

    // verdicts

    @Test fun verdictsAreRead() {
        assertEquals(Verdict(VerdictKind.OK), ClaudeParse.verdict("{\"verdict\":\"ok\",\"better\":\"x\",\"why\":\"y\"}"))
        assertEquals(
            Verdict(VerdictKind.ERROR, "les profils en long", "عبارة ثابتة."),
            ClaudeParse.verdict("Voici {\"verdict\":\"ERROR\",\"better\":\"les profils en long\",\"why\":\"عبارة ثابتة.\"}"),
        )
        assertEquals(VerdictKind.OTHER, ClaudeParse.verdict("{\"verdict\":\"other\"}").kind)
    }

    @Test fun aMistakeWithoutItsRightFormOrReasonIsOnlyADoubt() {
        assertEquals(VerdictKind.CHECK, ClaudeParse.verdict("{\"verdict\":\"error\",\"why\":\"خطأ\"}").kind)
        assertEquals(VerdictKind.CHECK, ClaudeParse.verdict("{\"verdict\":\"error\",\"better\":\"x\"}").kind)
    }

    @Test fun anUnknownVerdictIsUnreadable() {
        for (t in listOf("{\"verdict\":\"maybe\"}", "{}", "rien")) assertTrue(assertThrows(ApiError::class.java) { ClaudeParse.verdict(t) }.unreadable)
    }

    @Test fun theVerdictPromptHoldsBothSentences() {
        val p = Prompts.check("Je vous envoie le plan.", "أرسل لكم المخطط", "je vous ai envoyé le plan", listOf("plan"))
        for (t in listOf("Je vous envoie le plan.", "أرسل لكم المخطط", "<<<\nje vous ai envoyé le plan\n>>>", "plan")) assertTrue(t, p.contains(t))
    }

    // Mon jour with its words explained

    @Test fun monJourKeepsThePiecesThatFitAndDropsTheOthers() {
        val raw = """{"phrases":[
            {"fr":"On pose les buses.","ar":"نركّب الأنابيب.","tense":"present","lessons":[106,999],"note":"","parts":[{"fr":"On","role":"who","ar":"نحن"},{"fr":"pose","role":"verb","ar":"نركّب"},{"fr":"les buses","role":"thing","ar":"الأنابيب"}]},
            {"fr":"Je suis prêt.","ar":"أنا جاهز.","parts":[{"fr":"autre chose","role":"who","ar":"شيء"}]},
            {"fr":"C'est bon.","ar":"هذا جيد."},
            {"fr":"","ar":"فارغ"}]}"""
        val got = ClaudeParse.told(raw, setOf(106))
        assertEquals(listOf("On pose les buses.", "Je suis prêt.", "C'est bon."), got.map { it.first.fr })
        val b = got[0].second!!
        assertEquals(listOf(Role.WHO, Role.VERB, Role.THING), b.marked.parts.map { it.part.role })
        assertEquals(Tense.PRESENT, b.tense)
        assertEquals(listOf(106), b.lessonIds)
        assertEquals(null, got[1].second)
        assertEquals(null, got[2].second)
    }

    @Test fun aBreakdownIsKeptAsItWasRead() {
        val fr = "J’ai besoin du plan."
        val b = Breakdown(Markup.place(fr, listOf(Part("J'", Role.WHO, "أنا"), Part("ai besoin", Role.VERB, "عندي حاجة"), Part("du", Role.SMALL, "إلى الـ"), Part("plan", Role.THING, "المخطط")))!!, "أحتاج المخطط.", Tense.PRESENT, listOf(1), "ملاحظة")
        assertEquals("J’", b.marked.parts[0].part.fr) // the text's own apostrophe
        assertEquals(b, Explained.read(JSONObject(Explained.write(b)), fr, "", setOf(1)))
    }

    @Test fun aBreakdownThatDoesNotCoverTheSentenceIsUnreadable() {
        val raw = "{\"parts\":[{\"fr\":\"le\",\"role\":\"small\",\"ar\":\"الـ\"}]}"
        assertTrue(assertThrows(ApiError::class.java) { ClaudeParse.explained(raw, "On a terminé le remblai hier soir.", "", emptySet()) }.unreadable)
    }
}
