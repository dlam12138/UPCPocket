package moderation

// acNode represents one state in a rune-based Aho-Corasick automaton.
type acNode struct {
	next map[rune]int
	fail int
	mask uint8 // bit 0 = block, bit 1 = review
}

const (
	acFlagBlock  uint8 = 1 << 0
	acFlagReview uint8 = 1 << 1
)

// acAutomaton performs O(len(text)) multi-pattern substring matching over normalized runes.
type acAutomaton struct {
	nodes []acNode
}

func buildAC(blockWords, reviewWords []string) *acAutomaton {
	ac := &acAutomaton{
		nodes: []acNode{{next: make(map[rune]int, 64)}},
	}
	insert := func(word string, flag uint8) {
		if word == "" {
			return
		}
		cur := 0
		for _, r := range word {
			nxt, ok := ac.nodes[cur].next[r]
			if !ok {
				nxt = len(ac.nodes)
				if ac.nodes[cur].next == nil {
					ac.nodes[cur].next = make(map[rune]int, 1)
				}
				ac.nodes[cur].next[r] = nxt
				ac.nodes = append(ac.nodes, acNode{})
			}
			cur = nxt
		}
		ac.nodes[cur].mask |= flag
	}
	for _, w := range blockWords {
		insert(w, acFlagBlock)
	}
	for _, w := range reviewWords {
		insert(w, acFlagReview)
	}

	// BFS to build failure links and propagate output flags.
	queue := make([]int, 0, len(ac.nodes))
	for _, child := range ac.nodes[0].next {
		ac.nodes[child].fail = 0
		queue = append(queue, child)
	}
	for head := 0; head < len(queue); head++ {
		u := queue[head]
		for r, v := range ac.nodes[u].next {
			f := ac.nodes[u].fail
			for f != 0 {
				if nxt, ok := ac.nodes[f].next[r]; ok {
					f = nxt
					break
				}
				f = ac.nodes[f].fail
			}
			if nxt, ok := ac.nodes[f].next[r]; ok && nxt != v {
				ac.nodes[v].fail = nxt
			} else {
				ac.nodes[v].fail = 0
			}
			ac.nodes[v].mask |= ac.nodes[ac.nodes[v].fail].mask
			queue = append(queue, v)
		}
	}
	return ac
}

func (ac *acAutomaton) match(norm string) TextOutcome {
	if ac == nil || len(ac.nodes) <= 1 || norm == "" {
		return TextPass
	}
	state := 0
	foundReview := false
	for _, r := range norm {
		for state != 0 {
			if _, ok := ac.nodes[state].next[r]; ok {
				break
			}
			state = ac.nodes[state].fail
		}
		if nxt, ok := ac.nodes[state].next[r]; ok {
			state = nxt
		}
		m := ac.nodes[state].mask
		if m&acFlagBlock != 0 {
			return TextBlock
		}
		if m&acFlagReview != 0 {
			foundReview = true
		}
	}
	if foundReview {
		return TextReview
	}
	return TextPass
}
