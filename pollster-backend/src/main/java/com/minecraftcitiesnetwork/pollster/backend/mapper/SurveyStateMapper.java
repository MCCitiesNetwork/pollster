package com.minecraftcitiesnetwork.pollster.backend.mapper;

import com.minecraftcitiesnetwork.pollster.backend.SurveyStateRecord;
import org.apache.ibatis.annotations.Arg;
import org.apache.ibatis.annotations.ConstructorArgs;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.ResultMap;
import org.apache.ibatis.annotations.Results;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.jetbrains.annotations.Nullable;

import java.time.Instant;
import java.util.List;

public interface SurveyStateMapper {

    /** Fails with a duplicate-key error when the survey was opened before. */
    @Insert("""
            INSERT INTO pollster_survey_state (survey_id, content_hash, opened_at)
            VALUES (#{surveyId}, #{hash}, #{now})""")
    void insert(@Param("surveyId") String surveyId, @Param("hash") String hash, @Param("now") Instant now);

    @Update("UPDATE pollster_survey_state SET closed_at = #{now} WHERE survey_id = #{surveyId} AND closed_at IS NULL")
    int close(@Param("surveyId") String surveyId, @Param("now") Instant now);

    @Update("UPDATE pollster_survey_state SET closed_at = NULL WHERE survey_id = #{surveyId}")
    int reopen(@Param("surveyId") String surveyId);

    /** The one mapping from a state row to {@link SurveyStateRecord}; the other selects name it. */
    @Select("""
            SELECT survey_id, content_hash, opened_at, closed_at
            FROM pollster_survey_state WHERE survey_id = #{surveyId}""")
    @ConstructorArgs({
            @Arg(column = "survey_id", javaType = String.class),
            @Arg(column = "content_hash", javaType = String.class),
            @Arg(column = "opened_at", javaType = Instant.class),
            @Arg(column = "closed_at", javaType = Instant.class)})
    @Results(id = "state")
    @Nullable SurveyStateRecord select(@Param("surveyId") String surveyId);

    @Select("SELECT survey_id, content_hash, opened_at, closed_at FROM pollster_survey_state")
    @ResultMap("state")
    List<SurveyStateRecord> selectAll();

    @Select("""
            SELECT survey_id, content_hash, opened_at, closed_at
            FROM pollster_survey_state WHERE survey_id = #{surveyId} FOR UPDATE""")
    @ResultMap("state")
    @Nullable SurveyStateRecord selectForUpdate(@Param("surveyId") String surveyId);

    @Delete("DELETE FROM pollster_survey_state WHERE survey_id = #{surveyId}")
    int delete(@Param("surveyId") String surveyId);
}
