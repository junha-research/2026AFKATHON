package com.afkathon.psst.model;

public enum SectionCode {
    P("1. 문제인식 (Problem)", "문제인식"),
    S1("2. 실현가능성 (Solution)", "실현가능성"),
    S2("3. 성장전략 (Scale-up)", "성장전략"),
    T("4. 팀구성 (Team)", "팀구성");

    private final String defaultTitle;
    private final String shortTitle;

    SectionCode(String defaultTitle, String shortTitle) {
        this.defaultTitle = defaultTitle;
        this.shortTitle = shortTitle;
    }

    public String getDefaultTitle() {
        return defaultTitle;
    }

    public String getShortTitle() {
        return shortTitle;
    }
}
