export const reconcileRoundRobinPlayerOrder = (currentOrder: string[], eligibleJoinedPlayerIds: string[]): string[] => {
  const eligible = new Set(eligibleJoinedPlayerIds)
  const retained = currentOrder.filter(id => eligible.has(id))
  const retainedSet = new Set(retained)
  return [...retained, ...eligibleJoinedPlayerIds.filter(id => !retainedSet.has(id))]
}
