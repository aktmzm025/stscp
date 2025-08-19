// BattleServiceImpl.java - 턴 관리 및 특수능력 완전 활성화
package com.milite.service;

import java.util.*;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import com.milite.battle.*;
import com.milite.dto.BattleResultDto;
import com.milite.dto.MonsterDto;
import com.milite.dto.PlayerDto;
import com.milite.dto.SkillDto;
import com.milite.mapper.CharacterStatusMapper;
import com.milite.mapper.MonsterMapper;
import com.milite.util.CommonUtil;
import com.milite.util.KoreanUtil;

import lombok.Setter;
import lombok.extern.log4j.Log4j;

@Log4j
@Service
public class BattleServiceImpl implements BattleService {

	@Setter(onMethod_ = @Autowired)
	private MonsterMapper monsterMapper;

	@Setter(onMethod_ = @Autowired)
	private CharacterStatusMapper characterStatusMapper;

	private final Map<String, PlayerDto> PlayerMemory = new HashMap<>();
	private final Map<String, BattleMonsterUnit> MonsterMemory = new HashMap<>();
	private final Map<String, BattleSession> SessionMemory = new HashMap<>();

	// 🔧 수정: 플레이어 액션 처리 (턴 관리 및 특수능력 완전 적용)
	public BattleResultDto processNextAction(String PlayerID, SkillDto playerSkill, Integer targetIndex) {
		System.out.println("🎯=== 턴 기반 전투 처리 시작 ===");
		System.out.println("Player ID: " + PlayerID);
		System.out.println("Skill: " + (playerSkill != null ? playerSkill.getSkill_ID() + " - " + playerSkill.getElement() : "NULL"));
		System.out.println("Target Index: " + targetIndex);

		BattleSession session = SessionMemory.get(PlayerID);
		if (session == null) {
			System.out.println("❌ 전투 세션을 찾을 수 없습니다: " + PlayerID);
			return createErrorResult("전투 세션을 찾을 수 없습니다.");
		}

		System.out.println("📊 현재 세션 상태:");
		System.out.println("  - 플레이어 HP: " + session.getPlayer().getCurr_hp() + "/" + session.getPlayer().getMax_hp());
		System.out.println("  - 살아있는 몬스터: " + session.getEnemy().stream()
			.filter(BattleUnit::isAlive)
			.map(BattleUnit::getName)
			.collect(Collectors.toList()));
		System.out.println("  - 현재 턴: " + session.getCurrentTurn());

		// 전투 종료 확인
		BattleResultDto battleStatus = checkBattleEndCondition(session);
		if (battleStatus != null) {
			System.out.println("🏁 전투 종료 조건 충족");
			return battleStatus;
		}

		List<BattleLogEntry> allActionLogs = new ArrayList<>();
		
		// 🔧 새로 추가: 턴 시작 처리
		System.out.println("🌅 턴 시작 처리");
		processTurnStart(session, allActionLogs);
		
		// 1단계: 플레이어 액션 처리
		System.out.println("⚔️ 1단계: 플레이어 공격 처리");
		BattleResultDto playerResult = processPlayerAction(session, playerSkill, targetIndex, allActionLogs);
		
		if (playerResult.isDefeated()) {
			System.out.println("💀 플레이어 액션으로 전투 종료");
			return playerResult;
		}

		// 2단계: 몬스터 반격 처리
		System.out.println("👹 2단계: 몬스터 반격 처리");
		List<BattleResultDto> monsterResults = processAllMonsterCounterAttacks(session, allActionLogs);
		
		// 몬스터 반격으로 인한 패배 확인
		for (BattleResultDto monsterResult : monsterResults) {
			if (monsterResult.isDefeated()) {
				System.out.println("💀 몬스터 반격으로 플레이어 패배");
				return monsterResult;
			}
		}

		// 🔧 새로 추가: 턴 종료 처리
		System.out.println("🌆 턴 종료 처리");
		processTurnEnd(session, allActionLogs);

		// 🔧 새로 추가: 상태이상 처리
		System.out.println("🔮 상태이상 처리");
		processStatusEffects(session, allActionLogs);

		// 3단계: 전투 종료 확인
		System.out.println("🔍 3단계: 전투 종료 확인");
		BattleResultDto endCheck = checkBattleEndCondition(session);
		if (endCheck != null) {
			System.out.println("🏁 전투 종료: " + endCheck.getMessage());
			return endCheck;
		}

		// 턴 증가
		session.setCurrentTurn(session.getCurrentTurn() + 1);
		System.out.println("🔄 턴 증가: " + session.getCurrentTurn());

		session.getBattleLog().addAll(allActionLogs);
		
		System.out.println("✅ 턴 처리 완료");
		System.out.println("===========================================");
		
		return createActionResult(playerResult, session, allActionLogs);
	}

	// 🔧 새로 추가: 턴 시작 처리
	private void processTurnStart(BattleSession session, List<BattleLogEntry> allLogs) {
		BattleContext context = new BattleContext(session, session.getCurrentTurn());
		
		// 플레이어 턴 시작 (확장 가능)
		
		// 몬스터들 턴 시작 특수능력
		for (BattleMonsterUnit monster : session.getEnemy()) {
			if (monster.isAlive()) {
				System.out.println("🌅 " + monster.getName() + " 턴 시작 특수능력 실행");
				monster.executeOnTurnStart(context);
			}
		}
		
		context.executeDelayedActions();
		allLogs.addAll(context.getLogs());
	}

	// 🔧 새로 추가: 턴 종료 처리  
	private void processTurnEnd(BattleSession session, List<BattleLogEntry> allLogs) {
		BattleContext context = new BattleContext(session, session.getCurrentTurn());
		
		// 플레이어 턴 종료 (확장 가능)
		
		// 몬스터들 턴 종료 특수능력
		for (BattleMonsterUnit monster : session.getEnemy()) {
			if (monster.isAlive()) {
				System.out.println("🌆 " + monster.getName() + " 턴 종료 특수능력 실행");
				monster.executeOnTurnEnd(context);
			}
		}
		
		context.executeDelayedActions();
		allLogs.addAll(context.getLogs());
	}

	// 🔧 새로 추가: 상태이상 처리
	private void processStatusEffects(BattleSession session, List<BattleLogEntry> allLogs) {
		BattleContext context = new BattleContext(session, session.getCurrentTurn());
		
		System.out.println("🔮 상태이상 효과 처리 시작");
		session.processStatusEffects(context);
		
		context.executeDelayedActions();
		allLogs.addAll(context.getLogs());
		System.out.println("✅ 상태이상 효과 처리 완료");
	}

	// 플레이어 액션 처리 (기존 코드 유지)
	private BattleResultDto processPlayerAction(BattleSession session, SkillDto skill, Integer targetIndex, List<BattleLogEntry> allLogs) {
		System.out.println("🗡️ 플레이어 공격 시작");
		
		List<BattleLogEntry> actionLogs = new ArrayList<>();
		BattleContext context = new BattleContext(session, session.getCurrentTurn());

		PlayerDto player = session.getPlayer();
		
		if (skill == null) {
			System.out.println("❌ 스킬 정보가 없습니다");
			return createErrorResult("스킬 정보가 없습니다");
		}

		System.out.println("📋 스킬 정보:");
		System.out.println("  - ID: " + skill.getSkill_ID());
		System.out.println("  - 속성: " + skill.getElement());
		System.out.println("  - 피해량: " + skill.getMin_damage() + "~" + skill.getMax_damage());
		System.out.println("  - 타겟: " + skill.getTarget());
		System.out.println("  - 상태이상: " + skill.getStatusEffectName() + " (" + skill.getStatusEffectRate() + "%, " + skill.getStatusEffectTurn() + "턴)");

		// 유효한 타겟 확인
		List<BattleUnit> validTargets = getValidTargets(session);
		if (validTargets.isEmpty()) {
			System.out.println("❌ 유효한 타겟이 없습니다");
			return createErrorResult("공격할 수 있는 몬스터가 없습니다");
		}

		System.out.println("🎯 유효한 타겟들:");
		for (int i = 0; i < validTargets.size(); i++) {
			BattleUnit target = validTargets.get(i);
			if (target instanceof BattleMonsterUnit) {
				BattleMonsterUnit monster = (BattleMonsterUnit) target;
				System.out.println("  [" + i + "] " + monster.getName() + " HP:" + monster.getHp() + "/" + monster.getMax_hp());
			}
		}

		// 타겟 인덱스 검증
		if (targetIndex == null || targetIndex >= validTargets.size() || targetIndex < 0) {
			System.out.println("⚠️ 잘못된 타겟 인덱스, 첫 번째 몬스터로 설정: " + targetIndex + " → 0");
			targetIndex = 0;
		}

		BattleUnit target = validTargets.get(targetIndex);
		System.out.println("🎯 최종 타겟: " + target.getName());

		// 실제 전투 처리
		List<BattleUnit> allUnits = new ArrayList<>();
		allUnits.add(player);
		allUnits.addAll(session.getEnemy());

		System.out.println("⚔️ 전투 실행 중...");
		BattleResultDto attackResult = session.battleTurn(player, allUnits, targetIndex, skill, context);

		System.out.println("📊 전투 결과:");
		System.out.println("  - 메시지: " + attackResult.getMessage());
		System.out.println("  - 피해량: " + attackResult.getDamage());
		System.out.println("  - 명중 여부: " + attackResult.isHit());
		System.out.println("  - 타겟 체력: " + target.getHp() + "/" + (target instanceof BattleMonsterUnit ? ((BattleMonsterUnit) target).getMax_hp() : "?"));

		// 지연된 액션 실행
		context.executeDelayedActions();

		actionLogs.addAll(attackResult.getBattleLog());
		actionLogs.addAll(context.getLogs());
		allLogs.addAll(actionLogs);

		System.out.println("✅ 플레이어 공격 완료");
		return attackResult;
	}

	// 몬스터 반격 처리 (기존 코드 유지)
	private List<BattleResultDto> processAllMonsterCounterAttacks(BattleSession session, List<BattleLogEntry> allLogs) {
		List<BattleResultDto> results = new ArrayList<>();
		List<BattleMonsterUnit> aliveMonsters = session.getEnemy().stream()
			.filter(BattleUnit::isAlive)
			.collect(Collectors.toList());

		System.out.println("👹 살아있는 몬스터 " + aliveMonsters.size() + "마리가 반격합니다");

		for (int i = 0; i < aliveMonsters.size(); i++) {
			BattleMonsterUnit monster = aliveMonsters.get(i);
			System.out.println("👹 [" + (i+1) + "/" + aliveMonsters.size() + "] " + monster.getName() + " 반격 시작");
			
			BattleResultDto monsterResult = processMonsterAttack(session, monster, allLogs);
			results.add(monsterResult);

			System.out.println("📊 " + monster.getName() + " 반격 결과:");
			System.out.println("  - 피해량: " + monsterResult.getDamage());
			System.out.println("  - 플레이어 HP: " + session.getPlayer().getCurr_hp() + "/" + session.getPlayer().getMax_hp());

			// 플레이어가 죽으면 즉시 중단
			if (monsterResult.isDefeated()) {
				System.out.println("💀 " + monster.getName() + " 반격으로 플레이어 사망!");
				break;
			}
		}

		return results;
	}

	// 몬스터 공격 처리 (기존 코드 유지)
	private BattleResultDto processMonsterAttack(BattleSession session, BattleMonsterUnit monster, List<BattleLogEntry> allLogs) {
		System.out.println("👹 " + monster.getName() + " 공격 처리 시작");
		
		List<BattleLogEntry> actionLogs = new ArrayList<>();
		BattleContext context = new BattleContext(session, session.getCurrentTurn());

		PlayerDto player = session.getPlayer();
		if (!player.isAlive()) {
			System.out.println("❌ 플레이어가 이미 사망 상태");
			return createErrorResult("플레이어가 이미 사망했습니다");
		}

		System.out.println("📊 몬스터 정보:");
		System.out.println("  - 이름: " + monster.getName());
		System.out.println("  - HP: " + monster.getHp() + "/" + monster.getMax_hp());
		System.out.println("  - 공격력: " + monster.getMin_atk() + "~" + monster.getMax_atk());
		System.out.println("  - 특수능력: " + monster.getSpecial());

		// 실제 공격 처리
		List<BattleUnit> allUnits = new ArrayList<>();
		allUnits.add(player);
		
		BattleResultDto attackResult = session.battleTurn(monster, allUnits, context);

		System.out.println("📊 몬스터 공격 결과:");
		System.out.println("  - 메시지: " + attackResult.getMessage());
		System.out.println("  - 피해량: " + attackResult.getDamage());
		System.out.println("  - 명중 여부: " + attackResult.isHit());
		System.out.println("  - 플레이어 HP: " + player.getCurr_hp() + "/" + player.getMax_hp());

		// 지연된 액션 실행
		context.executeDelayedActions();

		actionLogs.addAll(attackResult.getBattleLog());
		actionLogs.addAll(context.getLogs());
		allLogs.addAll(actionLogs);

		System.out.println("✅ " + monster.getName() + " 공격 완료");
		return attackResult;
	}

	// 🔧 수정: 전투 시작 (이니셔티브 시스템 추가)
	@Override
	public BattleResultDto battle(String PlayerID) {
		System.out.println("🎮=== 새로운 전투 시작 (이니셔티브 시스템 적용) ===");
		System.out.println("Player ID: " + PlayerID);
		
		if (PlayerID == null) {
			System.out.println("❌ 플레이어 ID가 없습니다");
			return createErrorResult("플레이어 정보가 없습니다.");
		}

		// 플레이어 정보 불러오기
		PlayerDto Player = getPlayerInfo(PlayerID);
		if (Player == null) {
			System.out.println("❌ 플레이어 정보를 찾을 수 없습니다: " + PlayerID);
			return createErrorResult("플레이어 정보가 없습니다.");
		}

		System.out.println("👤 플레이어 정보:");
		System.out.println("  - 이름: " + Player.getUsing_Character());
		System.out.println("  - HP: " + Player.getCurr_hp() + "/" + Player.getMax_hp());
		System.out.println("  - 공격력: " + Player.getAtk());
		System.out.println("  - 행운: " + Player.getLuck());
		System.out.println("  - 위치: " + Player.getWhereSession() + " 스테이지 " + Player.getWhereStage());

		// 랜덤 몬스터 생성
		ArrayList<MonsterDto> EnemyData = generateRandomEnemies(Player.getWhereSession(), Player.getWhereStage());
		ArrayList<BattleMonsterUnit> enemy = new ArrayList<>();
		
		System.out.println("👹 생성된 몬스터들:");
		for (int i = 0; i < EnemyData.size(); i++) {
			MonsterDto dto = EnemyData.get(i);
			BattleMonsterUnit monster = new BattleMonsterUnit(dto);
			enemy.add(monster);
			
			System.out.println("  [" + (i+1) + "] " + monster.getName());
			System.out.println("      - ID: " + monster.getID());
			System.out.println("      - HP: " + monster.getHp() + "/" + monster.getMax_hp());
			System.out.println("      - 공격력: " + monster.getMin_atk() + "~" + monster.getMax_atk());
			System.out.println("      - 속성: " + monster.getElement());
			System.out.println("      - 특수능력: " + monster.getSpecial());
		}

		// 🔧 새로 추가: 이니셔티브 시스템으로 액션 순서 결정
		List<BattleUnit> actionOrder = createActionOrderByInitiative(Player, enemy);
		System.out.println("⚡ 이니셔티브 기반 액션 순서:");
		for (int i = 0; i < actionOrder.size(); i++) {
			BattleUnit unit = actionOrder.get(i);
			int initiative = unit.getInitiative();
			System.out.println("  " + (i+1) + ". " + unit.getName() + " (" + unit.getUnitType() + ") - 이니셔티브: " + initiative);
		}

		// 전투 세션 생성
		int sessionID = generateSessionID();
		BattleSession session = new BattleSession(sessionID, Player, enemy, false, 1, new ArrayList<>(), actionOrder, 0);

		// 메모리에 저장
		saveToMemory(PlayerID, Player, enemy, session);

		System.out.println("✅ 전투 시스템 초기화 완료 (이니셔티브 시스템 적용)");
		System.out.println("=== 전투 시작! ===");
		
		return new BattleResultDto("전투 시작", 0, 0, false, false, new ArrayList<>());
	}

	// 🔧 새로 추가: 이니셔티브 기반 액션 순서 생성
	private List<BattleUnit> createActionOrderByInitiative(PlayerDto player, ArrayList<BattleMonsterUnit> enemy) {
		List<BattleUnit> allUnits = new ArrayList<>();
		allUnits.add(player);
		allUnits.addAll(enemy);
		
		// 이니셔티브 순으로 정렬 (높은 순서부터)
		allUnits.sort((a, b) -> Integer.compare(b.getInitiative(), a.getInitiative()));
		
		System.out.println("📊 이니셔티브 계산 결과:");
		for (BattleUnit unit : allUnits) {
			System.out.println("  - " + unit.getName() + ": " + unit.getInitiative() + 
							 (unit.hasSwift() ? " (Swift 보너스)" : "") +
							 (unit.hasPlayerPriority() ? " (플레이어 우선권)" : ""));
		}
		
		return allUnits;
	}

	// 몬스터 생성 함수 (기존 코드 유지)
	private ArrayList<MonsterDto> generateRandomEnemies(String session, int WhereStage) {
		System.out.println("🎲 랜덤 몬스터 생성 시작");
		System.out.println("  - 세션: " + session);
		System.out.println("  - 스테이지: " + WhereStage);

		ArrayList<MonsterDto> enemies = new ArrayList<>();
		String type = determineMonsterType(WhereStage);
		int monsterCount = determineMonsterCount(WhereStage);

		System.out.println("  - 몬스터 타입: " + type);
		System.out.println("  - 몬스터 수: " + monsterCount);

		List<MonsterDto> availableMonsters = monsterMapper.MonsterList(session, type);
		
		if (availableMonsters == null || availableMonsters.isEmpty()) {
			System.out.println("⚠️ 해당 조건의 몬스터가 없어서 다른 세션에서 가져옵니다");
			availableMonsters = new ArrayList<>();
			
			String[] allSessions = {"Fire", "Water", "Grass"};
			for (String otherSession : allSessions) {
				List<MonsterDto> otherMonsters = monsterMapper.MonsterList(otherSession, type);
				if (otherMonsters != null && !otherMonsters.isEmpty()) {
					availableMonsters.addAll(otherMonsters);
				}
			}
		}

		if (availableMonsters == null || availableMonsters.isEmpty()) {
			System.out.println("❌ 생성할 수 있는 몬스터가 없습니다!");
			return createDefaultMonsters();
		}

		System.out.println("📋 사용 가능한 몬스터 풀: " + availableMonsters.size() + "마리");

		for (int i = 0; i < monsterCount; i++) {
			int randomIndex = CommonUtil.randomIndex(availableMonsters.size());
			MonsterDto selectedMonster = availableMonsters.get(randomIndex);
			
			MonsterDto monsterCopy = new MonsterDto();
			monsterCopy.setMonsterID(selectedMonster.getMonsterID());
			monsterCopy.setName(selectedMonster.getName());
			monsterCopy.setSession(selectedMonster.getSession());
			monsterCopy.setType(selectedMonster.getType());
			monsterCopy.setElement(selectedMonster.getElement());
			monsterCopy.setMin_hp(selectedMonster.getMin_hp());
			monsterCopy.setMax_hp(selectedMonster.getMax_hp());
			monsterCopy.setMin_atk(selectedMonster.getMin_atk());
			monsterCopy.setMax_atk(selectedMonster.getMax_atk());
			monsterCopy.setLuck(selectedMonster.getLuck());
			monsterCopy.setSpecial(selectedMonster.getSpecial());
			monsterCopy.setDescription(selectedMonster.getDescription());
			
			enemies.add(monsterCopy);
			
			System.out.println("🎲 선택된 몬스터 " + (i+1) + ": " + selectedMonster.getName());
			
			if (availableMonsters.size() > 1) {
				availableMonsters.remove(randomIndex);
			}
		}

		return enemies;
	}

	// 스테이지별 몬스터 타입/수 결정 (기존 코드 유지)
	private String determineMonsterType(int stage) {
		if (stage == 5) return "MiddleBoss";
		if (stage == 10) return "Boss";
		return "Common";
	}

	private int determineMonsterCount(int stage) {
		if (stage <= 3) return 1;
		if (stage <= 7) {
			return CommonUtil.Dice(2);
		}
		if (stage <= 9) return 2;
		return 1;
	}

	private ArrayList<MonsterDto> createDefaultMonsters() {
		System.out.println("🔧 기본 몬스터 생성 (fallback)");
		ArrayList<MonsterDto> defaults = new ArrayList<>();
		
		MonsterDto defaultMonster = new MonsterDto();
		defaultMonster.setMonsterID(999);
		defaultMonster.setName("기본 몬스터");
		defaultMonster.setElement("None");
		defaultMonster.setMin_hp(20);
		defaultMonster.setMax_hp(30);
		defaultMonster.setMin_atk(5);
		defaultMonster.setMax_atk(8);
		defaultMonster.setLuck(5);
		defaultMonster.setSpecial(null);
		defaultMonster.setDescription("기본 테스트 몬스터");
		
		defaults.add(defaultMonster);
		return defaults;
	}

	// 🔧 수정: 상태 조회 시 실시간 몬스터 정보 업데이트 (상태이상 포함)
	@Override
	public Map<String, Object> getBattleStatus(String playerID) {
		System.out.println("📊 실시간 전투 상태 조회 (상태이상 포함): " + playerID);
		
		BattleSession session = SessionMemory.get(playerID);
		if (session == null) {
			System.out.println("❌ 세션을 찾을 수 없음: " + playerID);
			Map<String, Object> errorStatus = new HashMap<>();
			errorStatus.put("error", "전투 세션을 찾을 수 없음");
			return errorStatus;
		}

		// 살아있는 몬스터들의 실시간 상세 정보 (상태이상 포함)
		List<Map<String, Object>> monsterDetails = new ArrayList<>();
		List<String> aliveMonsterNames = new ArrayList<>();
		
		System.out.println("👹 실시간 몬스터 상태 확인 (상태이상 포함):");
		for (int i = 0; i < session.getEnemy().size(); i++) {
			BattleMonsterUnit monster = session.getEnemy().get(i);
			
			System.out.println("  [" + i + "] " + monster.getName() + " - 생존: " + monster.isAlive() + 
							 ", HP: " + monster.getHp() + "/" + monster.getMax_hp() +
							 ", 상태이상: " + monster.getStatusEffects());
			
			if (monster.isAlive()) {
				aliveMonsterNames.add(monster.getName());
				
				Map<String, Object> monsterInfo = new HashMap<>();
				monsterInfo.put("name", monster.getName());
				monsterInfo.put("hp", monster.getHp());
				monsterInfo.put("maxHp", monster.getMax_hp());
				monsterInfo.put("element", monster.getElement());
				monsterInfo.put("special", monster.getSpecial());
				monsterInfo.put("minAtk", monster.getMin_atk());
				monsterInfo.put("maxAtk", monster.getMax_atk());
				monsterInfo.put("luck", monster.getLuck());
				monsterInfo.put("id", monster.getID());
				monsterInfo.put("alive", monster.isAlive());
				monsterInfo.put("statusEffects", monster.getStatusEffects()); // 🔧 새로 추가: 상태이상 정보
				
				monsterDetails.add(monsterInfo);
			}
		}

		// 🔧 새로 추가: 플레이어 상태이상 정보
		Map<String, Integer> playerStatusEffects = session.getPlayer().getStatusEffects();
		System.out.println("👤 플레이어 상태이상: " + playerStatusEffects);

		Map<String, Object> status = new HashMap<>();
		status.put("isFinished", session.isFinished());
		status.put("currentTurn", session.getCurrentTurn());
		status.put("needsPlayerInput", true);
		status.put("playerHp", session.getPlayer().getCurr_hp());
		status.put("playerMaxHp", session.getPlayer().getMax_hp());
		status.put("playerStatusEffects", playerStatusEffects); // 🔧 새로 추가: 플레이어 상태이상
		status.put("aliveMonsters", aliveMonsterNames);
		status.put("monsterDetails", monsterDetails);

		System.out.println("✅ 실시간 상태 조회 완료 (상태이상 포함):");
		System.out.println("  - 플레이어 HP: " + session.getPlayer().getCurr_hp());
		System.out.println("  - 플레이어 상태이상: " + playerStatusEffects);
		System.out.println("  - 살아있는 몬스터: " + aliveMonsterNames.size() + "마리");

		return status;
	}

	// 유틸리티 메서드들 (기존 코드 유지)
	private List<BattleUnit> getValidTargets(BattleSession session) {
		return session.getEnemy().stream()
			.filter(BattleUnit::isAlive)
			.collect(Collectors.toList());
	}

	private BattleResultDto createErrorResult(String message) {
		System.out.println("❌ 에러 결과 생성: " + message);
		return new BattleResultDto(message, 0, 0, false, false, new ArrayList<>());
	}

	private BattleResultDto createActionResult(BattleResultDto baseResult, BattleSession session, List<BattleLogEntry> logs) {
		return new BattleResultDto(
			baseResult.getMessage(), 
			baseResult.getDamage(), 
			baseResult.getNewHp(),
			baseResult.isHit(), 
			baseResult.isDefeated(), 
			logs
		);
	}

	private BattleResultDto checkBattleEndCondition(BattleSession session) {
		boolean playerAlive = session.getPlayer().isAlive();
		boolean anyMonsterAlive = session.getEnemy().stream().anyMatch(BattleUnit::isAlive);

		if (!playerAlive) {
			session.setFinished(true);
			System.out.println("💀 플레이어 패배!");
			return new BattleResultDto("플레이어 패배", 0, 0, false, true, session.getBattleLog());
		} else if (!anyMonsterAlive) {
			session.setFinished(true);
			System.out.println("🏆 플레이어 승리!");
			return new BattleResultDto("플레이어 승리", 0, 0, false, true, session.getBattleLog());
		}

		return null;
	}

	private void saveToMemory(String PlayerID, PlayerDto player, ArrayList<BattleMonsterUnit> enemy, BattleSession session) {
		PlayerMemory.put(PlayerID, player);
		SessionMemory.put(PlayerID, session);
		System.out.println("💾 전투 세션 저장 완료: " + PlayerID);
	}

	private int generateSessionID() {
		return (int) (Math.random() * 10000);
	}

	private PlayerDto getPlayerInfo(String PlayerID) {
		return characterStatusMapper.getPlayerInfo(PlayerID);
	}

	@Override
	public Map<String, Object> getSessionInfo(String playerID) {
		return getBattleStatus(playerID);
	}
}