package com.milite.service;

import java.util.Map;

import com.milite.dto.BattleResultDto;
import com.milite.dto.SkillDto;

public interface BattleService {
	public BattleResultDto battle(String PlayerId);
	
	public BattleResultDto processNextAction(String playerID, SkillDto playerSkill, Integer targetIndex);
	
	public Map<String, Object> getBattleStatus(String playerID);
	
	// 몬스터 상세 정보를 위한 세션 정보 조회 메서드 추가
	public Map<String, Object> getSessionInfo(String playerID);
}