import {describe, expect, it} from 'vitest'
import {reconcileRoundRobinPlayerOrder} from './RoundRobinPlayerOrder'

describe('round-robin player order', () => {
  it('removes departed players while preserving the chosen order', () => {
    expect(reconcileRoundRobinPlayerOrder(['paul', 'max', 'john'], ['max', 'john']))
      .toEqual(['max', 'john'])
  })

  it('appends newly eligible players without disturbing the chosen order', () => {
    expect(reconcileRoundRobinPlayerOrder(['paul', 'max'], ['max', 'john', 'paul']))
      .toEqual(['paul', 'max', 'john'])
  })
})
