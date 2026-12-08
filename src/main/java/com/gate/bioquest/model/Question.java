package com.gate.bioquest.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.List;

@JsonIgnoreProperties(ignoreUnknown = true)
public class Question {
    private Long id;
    private String type; // MCQ, MSQ, NAT
    private Integer marks;
    private String subject;
    private String topic;
    private String difficulty;
    private String source;
    private String question;
    private List<String> options;
    private Object answer; // List<Integer> for MCQ/MSQ, Double for NAT
    private Double tolerance;
    private List<Double> acceptedRange;
    private String explanation;
    private String section;
    private String syllabusTopicId;
    private String syllabusStatus;
    private String questionCode;
    private Integer year;
    private String imageUrl;
    private Integer estimatedTimeSeconds;
    private List<String> formulas;
    private List<String> concepts;
    private Integer revisionPriority = 1;
    private List<String> tags;

    // Getters and Setters
    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getType() { return type; }
    public void setType(String type) { this.type = type; }

    public Integer getMarks() { return marks; }
    public void setMarks(Integer marks) { this.marks = marks; }

    public String getSubject() { return subject; }
    public void setSubject(String subject) { this.subject = subject; }

    public String getTopic() { return topic; }
    public void setTopic(String topic) { this.topic = topic; }

    public String getDifficulty() { return difficulty; }
    public void setDifficulty(String difficulty) { this.difficulty = difficulty; }

    public String getSource() { return source; }
    public void setSource(String source) { this.source = source; }

    public String getQuestion() { return question; }
    public void setQuestion(String question) { this.question = question; }

    public List<String> getOptions() { return options; }
    public void setOptions(List<String> options) { this.options = options; }

    public Object getAnswer() { return answer; }
    public void setAnswer(Object answer) { this.answer = answer; }

    public Double getTolerance() { return tolerance; }
    public void setTolerance(Double tolerance) { this.tolerance = tolerance; }

    public List<Double> getAcceptedRange() { return acceptedRange; }
    public void setAcceptedRange(List<Double> acceptedRange) { this.acceptedRange = acceptedRange; }

    public String getExplanation() { return explanation; }
    public void setExplanation(String explanation) { this.explanation = explanation; }

    public String getSection() { return section; }
    public void setSection(String section) { this.section = section; }

    public String getSyllabusTopicId() { return syllabusTopicId; }
    public void setSyllabusTopicId(String syllabusTopicId) { this.syllabusTopicId = syllabusTopicId; }

    public String getSyllabusStatus() { return syllabusStatus; }
    public void setSyllabusStatus(String syllabusStatus) { this.syllabusStatus = syllabusStatus; }

    public String getQuestionCode() { return questionCode; }
    public void setQuestionCode(String questionCode) { this.questionCode = questionCode; }

    public Integer getYear() { return year; }
    public void setYear(Integer year) { this.year = year; }

    public String getImageUrl() { return imageUrl; }
    public void setImageUrl(String imageUrl) { this.imageUrl = imageUrl; }

    public Integer getEstimatedTimeSeconds() { return estimatedTimeSeconds; }
    public void setEstimatedTimeSeconds(Integer estimatedTimeSeconds) { this.estimatedTimeSeconds = estimatedTimeSeconds; }

    public List<String> getFormulas() { return formulas; }
    public void setFormulas(List<String> formulas) { this.formulas = formulas; }

    public List<String> getConcepts() { return concepts; }
    public void setConcepts(List<String> concepts) { this.concepts = concepts; }

    public Integer getRevisionPriority() { return revisionPriority; }
    public void setRevisionPriority(Integer revisionPriority) { this.revisionPriority = revisionPriority; }

    public List<String> getTags() { return tags; }
    public void setTags(List<String> tags) { this.tags = tags; }

    public boolean isPYQ() {
        return source != null && source.toUpperCase().contains("GATE");
    }
}
