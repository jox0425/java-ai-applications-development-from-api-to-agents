---
name: calculator
description: >
    This skill allows the agent to perform mathematical calculations, including arithmetic operations, exponentiation, trigonometric functions, and more. The agent should use this skill when it encounters user requests that involve calculating expressions, evaluating mathematical formulas, or solving numerical problems. The following operations are supported: addition, subtraction, multiplication, division, exponentiation, square roots, floor division, modulo operations, trigonometric functions (sine, cosine, tangent), and mathematical constants (like pi and e).
---

# Calculator Skill

The calculator skill enables the agent to perform a wide range of mathematical calculations. It can handle basic arithmetic operations, exponentiation, square roots, floor division, modulo operations, and trigonometric functions. The skill is designed to be used when the agent encounters user requests that involve calculating expressions, evaluating mathematical formulas, or solving numerical problems.

## Quick Start
The script takes an expression as a command-line argument:
  python /skills/calculator/scripts/calculate.py "<expression>"

The following is an example of how to use the calculator skill:

```
python /skills/calculator/scripts/calculate.py "2^10"
```

## Supported Operations
The following operations are supported:
- Addition: `+`
- Subtraction: `-`
- Multiplication: `*`
- Division: `/`
- Exponentiation: `^`
- Square root: `sqrt()`
- Floor division: `//`
- Modulo: `%`
- Trigonometric functions: `sin()`, `cos()`, `tan()`
- Mathematical constants: `pi`, `e`
- Grouping with parentheses: `()`

## Workflow
1. When the agent receives a user request that involves a mathematical calculation, it should first parse the request to identify the mathematical expression.
2. The agent should then construct a command to call the calculator script with the identified expression.
3. The agent should execute the command and capture the output.
4. The agent should return the result to the user in a clear and concise manner.
5. If the user request is ambiguous or unclear, the agent should ask for clarification before proceeding with the calculation.
6. If the calculation results in an error (e.g., division by zero, invalid expression), the agent should inform the user of the error and provide guidance on how to correct it.