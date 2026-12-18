/**
 * 游戏字典：取值来自 task.game_type 的列注释（cs2:1）。
 * 地图信息和任务两个页面都用这份，新游戏只在这一处加一项。
 */
export interface GameTypeOption {
  value: number
  label: string
}

export const GAME_TYPES: GameTypeOption[] = [
  { value: 1, label: 'CS2' },
]

export function gameLabel(value: number): string {
  return GAME_TYPES.find((item) => item.value === value)?.label ?? `#${value}`
}
