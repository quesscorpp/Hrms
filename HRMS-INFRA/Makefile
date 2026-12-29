
.PHONY: up down

ENV ?= staging

VALID_ENVS := staging production

ifeq ($(filter $(ENV),$(VALID_ENVS)),)
$(error Invalid ENV '$(ENV)'. Allowed values: staging, production)
endif

up:
	terraform -chdir=environments/$(ENV) apply

down:
	@powershell -NoProfile -Command "$$confirm = Read-Host 'Type yes to destroy $(ENV) resources'; if ($$confirm -ceq 'yes') { terraform -chdir=environments/$(ENV) destroy } else { Write-Host 'Destroy cancelled.' }"
