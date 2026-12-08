package com.gate.bioquest.model;

import java.time.LocalDate;

public class Mistake {

    private Long questionId;
    private String syllabusTopicId;
    private String topic;
    private String mistakeCategory;
    private String rootCause;
    private String rootCauseNote;
    private boolean manualRootCause;
    private String confidence;
    private Object yourAnswer;
    private Object correctAnswer;
    private LocalDate date;
    private String status; // ACTIVE, REVIEW, MASTERED
    private int timesCorrected;
    private int mistakeCount;

    public Mistake() {}

    public String getSyllabusTopicId() { return syllabusTopicId; }
    public void setSyllabusTopicId(String syllabusTopicId) { this.syllabusTopicId = syllabusTopicId; }

    public String getMistakeCategory() { return mistakeCategory; }
    public void setMistakeCategory(String mistakeCategory) { this.mistakeCategory = mistakeCategory; }

    public String getRootCause() { return rootCause; }
    public void setRootCause(String rootCause) { this.rootCause = rootCause; }

    public String getRootCauseNote() { return rootCauseNote; }
    public void setRootCauseNote(String rootCauseNote) { this.rootCauseNote = rootCauseNote; }

    public boolean isManualRootCause() { return manualRootCause; }
    public void setManualRootCause(boolean manualRootCause) { this.manualRootCause = manualRootCause; }

    public String getConfidence() { return confidence; }
    public void setConfidence(String confidence) { this.confidence = confidence; }

    public int getMistakeCount() { return mistakeCount; }
    public void setMistakeCount(int mistakeCount) { this.mistakeCount = mistakeCount; }

    public Long getQuestionId() { return questionId; }
    public void setQuestionId(Long questionId) { this.questionId = questionId; }

    public String getTopic() { return topic; }
    public void setTopic(String topic) { this.topic = topic; }

    public Object getYourAnswer() { return yourAnswer; }
    public void setYourAnswer(Object yourAnswer) { this.yourAnswer = yourAnswer; }

    public Object getCorrectAnswer() { return correctAnswer; }
    public void setCorrectAnswer(Object correctAnswer) { this.correctAnswer = correctAnswer; }

    public LocalDate getDate() { return date; }
    public void setDate(LocalDate date) { this.date = date; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public int getTimesCorrected() { return timesCorrected; }
    public void setTimesCorrected(int timesCorrected) { this.timesCorrected = timesCorrected; }
}
