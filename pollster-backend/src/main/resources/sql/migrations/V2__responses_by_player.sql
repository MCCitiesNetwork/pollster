-- surveysCompletedBy looks responses up by player alone, which uq_response (survey_id first) cannot
-- serve. ix_survey repeated uq_response's leading column, so it only slowed every insert.
ALTER TABLE pollster_responses
  DROP INDEX ix_survey,
  ADD INDEX ix_player (player_uuid);
