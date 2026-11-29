# 10 MB sem quebra de linha: INVALID_OUTPUT sem estourar a memória do harness.
import sys
sys.stdin.readline()
sys.stdout.write("x" * 10_000_000)
sys.stdout.flush()
