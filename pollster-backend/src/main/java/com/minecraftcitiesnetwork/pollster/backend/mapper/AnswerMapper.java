package com.minecraftcitiesnetwork.pollster.backend.mapper;

import com.minecraftcitiesnetwork.pollster.backend.AnswerRowInput;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;

import java.util.List;

public interface AnswerMapper {

    /**
     * Every answer row of one response in one statement, so a submit makes one round trip for its
     * answers while it holds the survey's state row locked. {@code rows} must not be empty.
     */
    @Insert("""
            <script>
            INSERT INTO pollster_answers (response_id, question_key, option_key, text_value) VALUES
            <foreach collection="rows" item="row" separator=",">
              (#{responseId}, #{row.questionKey}, #{row.optionKey}, #{row.text})
            </foreach>
            </script>""")
    int insertAll(@Param("responseId") long responseId, @Param("rows") List<AnswerRowInput> rows);
}
