# Alerte de budget mensuelle (gratuite : les 2 premiers budgets AWS ne coûtent rien).
# Elle ne bloque rien : elle prévient par e-mail.

variable "alert_email" {
  description = "Adresse qui reçoit les alertes (dans terraform.tfvars, non versionné)"
  type        = string
}

variable "monthly_limit_usd" {
  description = "Plafond mensuel en dollars"
  type        = number
  default     = 20
}

resource "aws_budgets_budget" "monthly" {
  name         = "neobank-mensuel"
  budget_type  = "COST"
  limit_amount = tostring(var.monthly_limit_usd)
  limit_unit   = "USD"
  time_unit    = "MONTHLY"

  # 1) dépense réelle à 50 % du plafond
  notification {
    comparison_operator        = "GREATER_THAN"
    threshold                  = 50
    threshold_type             = "PERCENTAGE"
    notification_type          = "ACTUAL"
    subscriber_email_addresses = [var.alert_email]
  }

  # 2) dépense réelle au-delà du plafond
  notification {
    comparison_operator        = "GREATER_THAN"
    threshold                  = 100
    threshold_type             = "PERCENTAGE"
    notification_type          = "ACTUAL"
    subscriber_email_addresses = [var.alert_email]
  }

  # 3) prévision AWS : le mois va dépasser le plafond (prévient avant qu'il soit trop tard)
  notification {
    comparison_operator        = "GREATER_THAN"
    threshold                  = 100
    threshold_type             = "PERCENTAGE"
    notification_type          = "FORECASTED"
    subscriber_email_addresses = [var.alert_email]
  }
}

output "budget" {
  value = "${aws_budgets_budget.monthly.name} : ${var.monthly_limit_usd} USD/mois"
}
