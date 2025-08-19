package com.milite.battle;

import lombok.*;
import java.util.*;
import java.util.stream.Collectors;

import com.milite.dto.BattleResultDto;
import com.milite.dto.PlayerDto;
import com.milite.dto.SkillDto;
import com.milite.util.*;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class BattleSession {
	private int sessionID;
	private PlayerDto player;
	private ArrayList<BattleMonsterUnit> enemy;
	private boolean isFinished;
	private int currentTurn = 1;
	private List<BattleLogEntry> battleLog = new ArrayList<>();
	private List<BattleUnit> actionOrder = new ArrayList<>();
	private int currentActionIndex = 0;

	private static final Map<String, Map<String, Double>> ELEMENT_EFFECTIVENESS = Map.of(
			"Fire", Map.of("Grass", 1.2, "Water", 0.8, "Fire", 1.0, "None", 1.0), 
			"Water", Map.of("Fire", 1.2, "Grass", 0.8, "Water", 1.0, "None", 1.0), 
			"Grass", Map.of("Water", 1.2, "Fire", 0.8, "Grass", 1.0, "None", 1.0), 
			"None", Map.of("Fire", 1.0, "Water", 1.0, "Grass", 1.0, "None", 1.0));

	public BattleResultDto battleTurn(BattleUnit attacker, List<BattleUnit> allUnits, Integer targetIndex,
			SkillDto skill, BattleContext context) {
		if (!attacker.getUnitType().equals("Player")) {
			return new BattleResultDto("잘못된 대상 접근", 0, 0, false, false, null);
		}

		List<BattleUnit> validTargets = getValidTargets(allUnits, attacker);
		BattleState battleState = new BattleState();

		String actor = attacker.getName();
		String actorJosa = KoreanUtil.getJosa(actor, "이 ", "가 ");
		int attackerAtk = getAttackPower(attacker);

		for (int hitCount = 0; hitCount < skill.getHit_time(); hitCount++) {
			executeAttackByTypeWithContext(skill.getTarget(), validTargets, targetIndex, attacker, skill, attackerAtk,
					actor, actorJosa, battleState, context);
		}

		boolean isDefeated = checkBattleEnd(allUnits, attacker);
		String fullDetails = String.join("\n", battleState.getDetails());

		List<BattleLogEntry> currentBattleLog = new ArrayList<>();
		currentBattleLog.add(new BattleLogEntry(actor, "attack", fullDetails, 0));
		currentBattleLog.addAll(context.getLogs());

		return new BattleResultDto("플레이어 공격 완료", battleState.getTotalDamage(), 0, battleState.isAnyHit(), isDefeated,
				currentBattleLog);
	}

	public BattleResultDto battleTurn(BattleUnit attacker, List<BattleUnit> allUnits, Integer targetIndex,
			SkillDto skill) {
		BattleContext context = new BattleContext(this, this.currentTurn);
		return battleTurn(attacker, allUnits, targetIndex, skill, context);
	}

	public BattleResultDto battleTurn(BattleUnit attacker, List<BattleUnit> allUnits, BattleContext context) {
		BattleUnit player = getAlivePlayer(allUnits);
		if (player == null) {
			return new BattleResultDto("공격 대상 없음", 0, 0, false, true, new ArrayList<>());
		}
		return processMonsterAttackWithContext(attacker, player, context);
	}

	private void executeAttackByTypeWithContext(String targetType, List<BattleUnit> validTargets, Integer targetIndex,
			BattleUnit attacker, SkillDto skill, int attackerAtk, String actor, String actorJosa,
			BattleState battleState, BattleContext context) {
		switch (targetType) {
		case "Pick":
			if (targetIndex < validTargets.size()) {
				BattleUnit target = validTargets.get(targetIndex);
				if (target.isAlive()) {
					executeAttackOnTargetWithContext(attacker, target, skill, attackerAtk, actor, actorJosa,
							battleState, context);
				}
			}
			break;
		case "All":
			validTargets.stream().filter(BattleUnit::isAlive)
					.forEach(target -> executeAttackOnTargetWithContext(attacker, target, skill, attackerAtk, actor,
							actorJosa, battleState, context));
			break;
		case "Random":
			List<BattleUnit> aliveTargets = validTargets.stream().filter(BattleUnit::isAlive)
					.collect(Collectors.toList());
			if (!aliveTargets.isEmpty()) {
				int randomIndex = CommonUtil.Dice(aliveTargets.size()) - 1;
				BattleUnit target = aliveTargets.get(randomIndex);
				executeAttackOnTargetWithContext(attacker, target, skill, attackerAtk, actor, actorJosa, battleState,
						context);
			}
			break;
		}
	}

	private void executeAttackOnTargetWithContext(BattleUnit attacker, BattleUnit target, SkillDto skill,
			int attackerAtk, String actor, String actorJosa, BattleState battleState, BattleContext context) {
		int targetLuck = getTargetLuck(target);
		boolean isHit = isAttacked(targetLuck);

		if (isHit) {
			int baseDamage = calcAtk(attackerAtk, skill);
			double elementMultiplier = calculateElementMultiplier(skill.getElement(), getTargetElement(target));
			int finalDamage = (int) (baseDamage * elementMultiplier);

			// 🔧 새로 추가: 빙결된 몬스터에게 추가 피해
			boolean isFrozen = target.getStatusEffects().containsKey("Freeze");
			if (isFrozen) {
				finalDamage = (int) (finalDamage * 1.5); // 50% 추가 피해
			}

			// 🔧 새로 추가: 독에 걸린 몬스터는 방어력 감소로 추가 피해
			boolean isPoisoned = target.getStatusEffects().containsKey("Poison");
			if (isPoisoned) {
				finalDamage = (int) (finalDamage * 1.2); // 20% 추가 피해
			}

			String damageMessage = buildEnhancedDamageMessage(actor, actorJosa, target.getName(), finalDamage,
					elementMultiplier, isFrozen, isPoisoned);
			battleState.addDetail(damageMessage);

			boolean wasAliveBeforeHit = target.isAlive();

			context.damageUnit(target, finalDamage);
			battleState.addDamage(finalDamage);
			battleState.setAnyHit(true);

			// 상태이상 적용 로직
			applyStatusEffectIfApplicable(skill, target, context);

			// 🔧 새로 추가: 화상 공격으로 빙결 해제
			if (skill.getElement().equals("Fire") && isFrozen) {
				target.getStatusEffects().remove("Freeze");
				context.addLogEntry("System", "status_interaction", 
					target.getName() + "의 빙결이 화염 공격으로 녹아내렸습니다! 🔥🧊");
			}

			if (wasAliveBeforeHit && target instanceof BattleMonsterUnit) {
				BattleMonsterUnit monster = (BattleMonsterUnit) target;
				monster.executeOnDefensePerHit(attacker, finalDamage, context);
			}

			if (!target.isAlive()) {
				String defeatMessage = target.getName() + KoreanUtil.getJosa(target.getName(), "이 ", "가 ") + "쓰러졌습니다.";
				battleState.addDetail(defeatMessage);
			}
		} else {
			String missMessage = actor + actorJosa + target.getName() + "에게 공격을 가했으나 회피했습니다.";
			battleState.addDetail(missMessage);
		}
	}

	// 🔧 새로 추가: 강화된 피해 메시지 생성
	private String buildEnhancedDamageMessage(String actor, String actorJosa, String targetName, int damage,
			double elementMultiplier, boolean isFrozen, boolean isPoisoned) {
		StringBuilder message = new StringBuilder();
		message.append(actor).append(actorJosa).append(targetName).append("에게 ").append(damage).append("의 피해를 입혔습니다");
		
		List<String> bonuses = new ArrayList<>();
		
		if (elementMultiplier > 1.0) {
			bonuses.add("약점 공격");
		} else if (elementMultiplier < 1.0) {
			bonuses.add("저항됨");
		}
		
		if (isFrozen) {
			bonuses.add("빙결 보너스 +50%");
		}
		
		if (isPoisoned) {
			bonuses.add("독 취약 +20%");
		}
		
		if (!bonuses.isEmpty()) {
			message.append(" (").append(String.join(", ", bonuses)).append(")");
		}
		
		return message.toString();
	}

	// 상태이상 적용 메서드
	private void applyStatusEffectIfApplicable(SkillDto skill, BattleUnit target, BattleContext context) {
		if (skill.getStatusEffectName() == null || skill.getStatusEffectRate() == null || 
			skill.getStatusEffectRate() <= 0 || skill.getStatusEffectTurn() == null || 
			skill.getStatusEffectTurn() <= 0) {
			return; // 상태이상이 없는 스킬
		}

		// 확률 계산
		int roll = CommonUtil.Dice(100);
		if (roll <= skill.getStatusEffectRate()) {
			// 상태이상 적용 성공
			context.addStatusEffect(target, skill.getStatusEffectName(), skill.getStatusEffectTurn());
			
			String statusMessage = target.getName() + KoreanUtil.getJosa(target.getName(), "이 ", "가 ") + 
								 skill.getStatusEffectName() + " 상태에 걸렸습니다! (" + skill.getStatusEffectTurn() + "턴)";
			context.addLogEntry("System", "status_effect", statusMessage);
		}
	}

	// 🔧 핵심 수정: 몬스터 공격 시 빙결/기절 상태 체크
	private BattleResultDto processMonsterAttackWithContext(BattleUnit attacker, BattleUnit target,
			BattleContext context) {
		BattleMonsterUnit monster = (BattleMonsterUnit) attacker;
		String actor = attacker.getName();
		String actorJosa = KoreanUtil.getJosa(actor, "이 ", "가 ");
		BattleState battleState = new BattleState();

		// 🔧 핵심 수정: 빙결 상태 체크 - 빙결되면 공격 불가
		if (monster.getStatusEffects().containsKey("Freeze")) {
			String freezeMessage = actor + actorJosa + "빙결 상태로 인해 행동할 수 없습니다! 🧊";
			battleState.addDetail(freezeMessage);
			
			List<BattleLogEntry> currentBattleLog = new ArrayList<>();
			currentBattleLog.add(new BattleLogEntry(actor, "freeze_block", freezeMessage, 0));
			currentBattleLog.addAll(context.getLogs());

			// 빙결 상태면 공격하지 않고 즉시 리턴
			return new BattleResultDto("빙결로 인해 행동 불가", 0, target.getHp(), false, false, currentBattleLog);
		}

		// 🔧 추가: 기절 상태 체크 (향후 확장용)
		if (monster.getStatusEffects().containsKey("Stun")) {
			String stunMessage = actor + actorJosa + "기절 상태로 인해 행동할 수 없습니다! 💫";
			battleState.addDetail(stunMessage);
			
			List<BattleLogEntry> currentBattleLog = new ArrayList<>();
			currentBattleLog.add(new BattleLogEntry(actor, "stun_block", stunMessage, 0));
			currentBattleLog.addAll(context.getLogs());

			return new BattleResultDto("기절로 인해 행동 불가", 0, target.getHp(), false, false, currentBattleLog);
		}

		// 빙결/기절이 아닐 때만 정상 공격 진행
		int attackTimes = getMonsterAttackTimes(monster);

		for (int i = 0; i < attackTimes && target.isAlive(); i++) {
			int targetLuck = getTargetLuck(target);
			boolean isHit = isAttacked(targetLuck);
			
			monster.executeOnAttack(target, context);
			
			if (isHit) {
				int damage = calcMonsterAttack(monster);
				
				// 🔧 추가: 독 상태면 받는 피해 증가
				if (target.getStatusEffects().containsKey("Poison")) {
					damage = (int) (damage * 1.2); // 20% 증가
					String poisonBonus = " (독으로 인한 피해 증가!)";
					battleState.addDetail(actor + actorJosa + target.getName() + "에게 " + damage + "의 피해를 입혔습니다." + poisonBonus);
				} else {
					String damageMessage = actor + actorJosa + target.getName() + "에게 " + damage + "의 피해를 입혔습니다.";
					battleState.addDetail(damageMessage);
				}

				monster.executeOnHit(target, damage, context);
				
				context.damageUnit(target, damage);
				battleState.addDamage(damage);
				battleState.setAnyHit(true);

				if (!target.isAlive()) {
					String defeatMessage = target.getName() + KoreanUtil.getJosa(target.getName(), "이 ", "가 ")
							+ "쓰러졌습니다.";
					battleState.addDetail(defeatMessage);
					break;
				}
			} else {
				String missMessage = actor + actorJosa + target.getName() + "에게 공격했으나 회피했습니다.";
				battleState.addDetail(missMessage);
			}
		}

		// 턴당 한 번 피격 시 특수능력
		if (battleState.isAnyHit() && battleState.getTotalDamage() > 0) {
			monster.executeOnDefensePerTurn(attacker, battleState.getTotalDamage(), context);
		}

		boolean isPlayerDefeated = !target.isAlive();
		String fullDetails = String.join("\n", battleState.getDetails());

		List<BattleLogEntry> currentBattleLog = new ArrayList<>();
		currentBattleLog.add(new BattleLogEntry(actor, "attack", fullDetails, 0));
		currentBattleLog.addAll(context.getLogs());

		return new BattleResultDto("몬스터 공격 완료", battleState.getTotalDamage(), target.getHp(), battleState.isAnyHit(),
				isPlayerDefeated, currentBattleLog);
	}

	// 상태이상 처리 메서드
	public void processStatusEffects(BattleContext context) {
		List<BattleUnit> allUnits = new ArrayList<>();
		allUnits.add(player);
		allUnits.addAll(enemy);

		for (BattleUnit unit : allUnits) {
			if (!unit.isAlive() || unit.getStatusEffects() == null || unit.getStatusEffects().isEmpty()) {
				continue;
			}

			Map<String, Integer> statusEffects = new HashMap<>(unit.getStatusEffects());
			
			for (Map.Entry<String, Integer> entry : statusEffects.entrySet()) {
				String statusType = entry.getKey();
				int remainingTurns = entry.getValue();

				// 상태이상 효과 적용
				applyStatusEffectDamage(unit, statusType, context);

				// 턴 감소
				remainingTurns--;
				if (remainingTurns <= 0) {
					unit.getStatusEffects().remove(statusType);
					context.addLogEntry("System", "status_clear", 
						unit.getName() + "의 " + statusType + " 상태가 해제되었습니다.");
				} else {
					unit.getStatusEffects().put(statusType, remainingTurns);
				}
			}
		}
	}

	// 🔧 강화된 상태이상 피해 적용
	private void applyStatusEffectDamage(BattleUnit unit, String statusType, BattleContext context) {
		int damage = 0;
		String effectMessage = "";
		boolean isMonster = unit instanceof BattleMonsterUnit;

		switch (statusType) {
		case "Burn":
			if (isMonster) {
				// 몬스터 최대 HP의 3-5% 피해 (최소 8)
				BattleMonsterUnit monster = (BattleMonsterUnit) unit;
				damage = Math.max(8, monster.getMax_hp() * 4 / 100);
			} else {
				// 플레이어는 고정 5 피해
				damage = 5;
			}
			effectMessage = unit.getName() + "이(가) 화상으로 " + damage + "의 피해를 받았습니다! 🔥";
			break;
			
		case "Poison":
			if (isMonster) {
				// 몬스터 최대 HP의 2-4% 피해 (최소 6)
				BattleMonsterUnit monster = (BattleMonsterUnit) unit;
				damage = Math.max(6, monster.getMax_hp() * 3 / 100);
			} else {
				// 플레이어는 고정 3 피해
				damage = 3;
			}
			effectMessage = unit.getName() + "이(가) 독으로 " + damage + "의 피해를 받았습니다! ☠️";
			break;
			
		case "Freeze":
			// 빙결은 피해 없고 행동 제한만 (이미 위에서 처리됨)
			effectMessage = unit.getName() + "이(가) 빙결 상태로 움직일 수 없습니다! 🧊";
			break;
			
		case "Stun":
			// 기절도 피해 없고 행동 제한만
			effectMessage = unit.getName() + "이(가) 기절 상태로 행동할 수 없습니다! 💫";
			break;
		}

		if (damage > 0) {
			context.damageUnit(unit, damage);
		}
		
		if (!effectMessage.isEmpty()) {
			context.addLogEntry("StatusEffect", "status_damage", effectMessage);
		}
	}

	private double calculateElementMultiplier(String attackElement, String targetElement) {
		return ELEMENT_EFFECTIVENESS.getOrDefault(attackElement, ELEMENT_EFFECTIVENESS.get("None"))
				.getOrDefault(targetElement, 1.0);
	}

	private String getTargetElement(BattleUnit target) {
		if (target.getUnitType().equals("Monster")) {
			return ((BattleMonsterUnit) target).getElement();
		}
		return "None";
	}

	private String buildDamageMessage(String actor, String actorJosa, String targetName, int damage,
			double multiplier) {
		String baseMessage = actor + actorJosa + targetName + "에게 " + damage + "의 피해를 입혔습니다.";
		
		if (multiplier > 1.0) {
			baseMessage += " (약점 공격!)";
		} else if (multiplier < 1.0) {
			baseMessage += " (저항됨)";
		}
		
		return baseMessage;
	}

	private List<BattleUnit> getValidTargets(List<BattleUnit> allUnits, BattleUnit attacker) {
		return allUnits.stream().filter(unit -> unit.isAlive() && !unit.equals(attacker)).collect(Collectors.toList());
	}

	private BattleUnit getAlivePlayer(List<BattleUnit> allUnits) {
		return allUnits.stream().filter(unit -> unit.isAlive() && unit.getUnitType().equals("Player")).findFirst()
				.orElse(null);
	}

	private int getAttackPower(BattleUnit unit) {
		if (unit.getUnitType().equals("Player")) {
			return ((PlayerDto) unit).getAtk();
		}
		return 0;
	}

	private int calcMonsterAttack(BattleMonsterUnit monster) {
		int min_atk = monster.getMin_atk();
		int max_atk = monster.getMax_atk();
		return (int) (Math.random() * (max_atk - min_atk + 1)) + min_atk;
	}

	private int getMonsterAttackTimes(BattleMonsterUnit monster) {
		String special = monster.getSpecial();
		if (special != null) {
			switch (special) {
			case "DoubleAttack":
				return 2;
			case "TripleAttack":
				return 3;
			default:
				return 1;
			}
		}
		return 1;
	}

	private int getTargetLuck(BattleUnit target) {
		if (target.getUnitType().equals("Player")) {
			return ((PlayerDto) target).getLuck();
		} else if (target.getUnitType().equals("Monster")) {
			return ((BattleMonsterUnit) target).getLuck();
		}
		return 0;
	}

	private boolean checkBattleEnd(List<BattleUnit> allUnits, BattleUnit attacker) {
		if (attacker.getUnitType().equals("Player")) {
			return allUnits.stream().filter(unit -> unit.getUnitType().equals("Monster"))
					.noneMatch(BattleUnit::isAlive);
		} else {
			return allUnits.stream().filter(unit -> unit.getUnitType().equals("Player")).noneMatch(BattleUnit::isAlive);
		}
	}

	private boolean isAttacked(int luck) {
		int n = CommonUtil.Dice(15);
		int dodgeChance = n * 2 + luck;
		int roll = (int) (Math.random() * 100) + 1;
		return roll > dodgeChance;
	}

	private int calcAtk(int atk, SkillDto skill) {
		int calc = 0;
		int dmg_range = (int) (Math.random() * (skill.getMax_damage() - skill.getMin_damage() + 1)) + skill.getMin_damage();
		calc = calc + (int) (dmg_range + Math.floor(atk / 5));
		return calc;
	}

	@Data
	private static class BattleState {
		private List<String> details = new ArrayList<>();
		private int totalDamage = 0;
		private boolean anyHit = false;

		public BattleState() {
			this.details = new ArrayList<>();
			this.totalDamage = 0;
			this.anyHit = false;
		}

		public void addDetail(String detail) {
			this.details.add(detail);
		}

		public void addDamage(int damage) {
			this.totalDamage += damage;
		}
	}
}