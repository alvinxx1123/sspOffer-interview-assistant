package com.interview.assistant.model;

public class RagRetrievedSnippet {

    private int rank;
    private String text;
    private double score;
    private double vectorScore;
    private double bm25Score;
    private double rerankScore;
    private String citationId;
    private String company;
    private String department;
    private String position;
    private String source;
    private String type;
    private String experienceId;
    private String indexVersion;

    public int getRank() { return rank; }
    public void setRank(int rank) { this.rank = rank; }
    public String getText() { return text; }
    public void setText(String text) { this.text = text; }
    public double getScore() { return score; }
    public void setScore(double score) { this.score = score; }
    public double getVectorScore() { return vectorScore; }
    public void setVectorScore(double vectorScore) { this.vectorScore = vectorScore; }
    public double getBm25Score() { return bm25Score; }
    public void setBm25Score(double bm25Score) { this.bm25Score = bm25Score; }
    public double getRerankScore() { return rerankScore; }
    public void setRerankScore(double rerankScore) { this.rerankScore = rerankScore; }
    public String getCitationId() { return citationId; }
    public void setCitationId(String citationId) { this.citationId = citationId; }
    public String getCompany() { return company; }
    public void setCompany(String company) { this.company = company; }
    public String getDepartment() { return department; }
    public void setDepartment(String department) { this.department = department; }
    public String getPosition() { return position; }
    public void setPosition(String position) { this.position = position; }
    public String getSource() { return source; }
    public void setSource(String source) { this.source = source; }
    public String getType() { return type; }
    public void setType(String type) { this.type = type; }
    public String getExperienceId() { return experienceId; }
    public void setExperienceId(String experienceId) { this.experienceId = experienceId; }
    public String getIndexVersion() { return indexVersion; }
    public void setIndexVersion(String indexVersion) { this.indexVersion = indexVersion; }
}
