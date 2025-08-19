package com.milite.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Param;
import com.milite.dto.MonsterDto;

public interface MonsterMapper {
	// @Param 어노테이션으로 파라미터 명시적 바인딩
	public List<MonsterDto> MonsterList(@Param("session") String session, @Param("type") String type);
	public MonsterDto SummonServant();
}