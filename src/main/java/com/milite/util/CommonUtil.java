package com.milite.util;

import java.util.Random;

public class CommonUtil {
	private static final Random random = new Random();
	
	// 🔧 수정: 제대로 된 랜덤 함수
	public static int Dice(int n) {
		if (n <= 0) return 1;
		return random.nextInt(n) + 1;  // 1부터 n까지
	}
	
	// 🆕 추가: 0부터 시작하는 랜덤 (배열 인덱스용)
	public static int randomIndex(int size) {
		if (size <= 0) return 0;
		return random.nextInt(size);  // 0부터 size-1까지
	}

	public static String Card(int C, int H, int R, int L) {
		if (L + R + H + C != 100) {
			String Result;
			Result = "확률 설정 오류";
			return Result;
		} else {
			String Rarity = null;
			int r = Dice(100);  // 1부터 100까지

			if (r <= L) {
				Rarity = "Legendary";
			} else if (r <= L + R) {
				Rarity = "Rare";
			} else if (r <= L + R + H) {
				Rarity = "High";
			} else if (r <= L + R + H + C) {
				Rarity = "Common";
			}
			return Rarity;
		}
	}
}
