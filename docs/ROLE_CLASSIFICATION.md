# Role Classification — JobPilot AI

## Problem Identified (Task 1.17.10.4.2)
The legacy `RoleCategory` enum (`V1`–`V24`) contains only 5 software/engineering values and `RoleCategoryClassifier` defaulted every unrecognized title to `SDE_SOFTWARE_ENGINEER`. As a result, `263/268` live jobs were classified as `SDE_SOFTWARE_ENGINEER`, including Sales, Account Executive, Regional VP, HR, Legal, and Recruiting roles.

## Zero-Migration Solution (`RoleClassificationService`)
Implemented [RoleClassificationService.java](../backend/src/main/java/com/placementpilot/backend/job/collection/normalization/RoleClassificationService.java) with explicit `RoleFamily` values:
- `ENGINEERING` (16 specific role types: `SOFTWARE_ENGINEER`, `JAVA_DEVELOPER`, `BACKEND_DEVELOPER`, `FULL_STACK_DEVELOPER`, `FRONTEND_DEVELOPER`, `MOBILE_DEVELOPER`, `DATA_ENGINEER`, `MACHINE_LEARNING_ENGINEER`, `AI_ENGINEER`, `DEVOPS_ENGINEER`, `CLOUD_ENGINEER`, `SECURITY_ENGINEER`, `QA_AUTOMATION_ENGINEER`, `PLATFORM_ENGINEER`, `SOFTWARE_ENGINEERING_INTERN`, `GRADUATE_ENGINEER_TRAINEE`)
- `TECHNICAL_CUSTOMER_FACING` (`SOLUTIONS_ENGINEER`, `SALES_ENGINEER`, `FORWARD_DEPLOYED_ENGINEER`, `TECHNICAL_CONSULTANT`, `TECHNICAL_SUPPORT_ENGINEER`)
- `ENGINEERING_MANAGEMENT` (`ENGINEERING_MANAGER`)
- `NON_ENGINEERING` (`EXECUTIVE_LEADERSHIP`, `SALES`, `BUSINESS_DEVELOPMENT`, `ACCOUNT_MANAGEMENT`, `MARKETING`, `RECRUITMENT`, `HUMAN_RESOURCES`, `FINANCE`, `LEGAL`, `OPERATIONS`, `CUSTOMER_SUPPORT`, `PRODUCT_MANAGEMENT`, `DESIGN`, `OTHER`)
- `UNKNOWN` (never defaults to `SOFTWARE_ENGINEER`)

## Proposed Follow-Up Migration (`V25`, awaiting approval)
To persist expanded role categories directly on `jobs.role_category`, a forward-only `V25` migration expanding the CHECK constraint and backfilling non-engineering rows is recommended. No `V1`–`V24` migrations were modified.
