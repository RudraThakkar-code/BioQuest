package com.gate.bioquest;

import com.gate.bioquest.model.Blueprint;
import com.gate.bioquest.model.EvaluationResult;
import com.gate.bioquest.model.Mistake;
import com.gate.bioquest.model.Question;
import com.gate.bioquest.service.QuestionBankService;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class BioQuestMavenTests {

    @Test
    void loadsGateBtQuestionBankViaJackson() throws Exception {
        QuestionBankService svc = new QuestionBankService();
        svc.loadQuestions();
        List<Question> all = svc.getAllQuestions();
        assertTrue(all.size() >= 141, "Expected the original practice bank, got " + all.size());
    }

    @Test
    void mistakeRootCauseModelSupportsTaxonomyAndNotes() {
        Mistake m = new Mistake();
        m.setQuestionId(202601L);
        m.setRootCause("UNIT_SIGN_TRAP");
        m.setRootCauseNote("Convert fermenter L to mL before N0 calc");
        m.setManualRootCause(true);
        assertEquals("UNIT_SIGN_TRAP", m.getRootCause());
        assertTrue(m.isManualRootCause());
        assertNotNull(m.getRootCauseNote());
    }

    @Test
    void blueprintAndEvaluationResultModelsCompileAndStoreMetrics() {
        Blueprint bp = new Blueprint();
        bp.setName("NAT_MATH_DRILL");
        bp.setDuration(35);
        bp.setSubjects(Map.of("Engineering Mathematics NAT", 6, "Bioprocess NAT", 9));
        assertEquals(35, bp.getDuration());

        EvaluationResult res = new EvaluationResult();
        res.setTotalMarks(78.33);
        res.setTotalAttempted(58);
        res.setTotalCorrect(51);
        assertEquals(78.33, res.getTotalMarks(), 1e-6);
    }
}
