package com.campusconnect.campus;

import com.campusconnect.campus.CampusRecords.ScopedRecord;
import jakarta.persistence.*;
import java.time.Instant;
public final class CodingRecords {
    @Entity(name="CodingProblem") @Table(name="cc_coding_problems")
    public static class Problem extends ScopedRecord {
        public String authorId,title,topic,difficulty;
        @Column(length=12000) public String statement;
        @Column(length=4000) public String hints;
        public boolean published;
        public Instant opensAt,closesAt;
    }
    @Entity(name="CodingTestCase") @Table(name="cc_coding_cases")
    public static class TestCase extends ScopedRecord {
        public String problemId;
        @Column(length=10000) public String input,expected;
        public boolean sample;
    }
    @Entity(name="CodingSubmission") @Table(name="cc_coding_submissions")
    public static class Submission extends ScopedRecord {
        public String studentId,problemId,language,verdict;
        public int passed,total;
        @Column(length=20000) public String source;
    }
}
