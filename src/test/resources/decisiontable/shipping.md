# Shipping discount

Read by DecisionTableFileTest: a title and this text come before the table and are ignored.

| id         | tier         | total        | discount | reason            |
|------------|--------------|--------------|---------:|-------------------|
| goldLarge  | GOLD         | >= 1000      | 0.20     | Gold, large order |
| gold       | GOLD         | [100..1000)  | 0.10     | Gold              |
| silver     | SILVER       | >= 100       | 0.05     | Silver            |
