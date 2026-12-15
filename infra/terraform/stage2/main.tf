# Stage 2 (plan_dep.pdf §10 et §12.4), sans Elastic IP pour l'instant (décision du 14/12/2026 : pas de frais
# d'IP quand le serveur est arrêté). Ajoute le volume de données persistant et le dépôt ECR manquant.
# L'hôte du Stage 1 est seulement lu.

data "aws_instance" "app_host" {
  filter {
    name   = "tag:Name"
    values = [var.instance_name]
  }

  filter {
    name   = "instance-state-name"
    values = ["running", "stopped"]
  }
}

# ---------------------------------------------------------------- Volume de données (PostgreSQL, Kafka, KYC, APK)

resource "aws_ebs_volume" "data" {
  availability_zone = data.aws_instance.app_host.availability_zone
  size              = var.data_volume_size
  type              = "gp3"
  encrypted         = true

  tags = {
    Name = "neobank-data"
  }

  # Les données survivent à la recréation du serveur ; une suppression doit être une décision explicite
  lifecycle {
    prevent_destroy = true
  }
}

resource "aws_volume_attachment" "data" {
  device_name = var.data_device_name
  volume_id   = aws_ebs_volume.data.id
  instance_id = data.aws_instance.app_host.id
}

# ---------------------------------------------------------------- Dépôt ECR de release-service

# Mêmes réglages que les 8 dépôts de la fondation (immuable, scan à l'envoi, AES256, rétention)
resource "aws_ecr_repository" "release_service" {
  name                 = "neobank/release-service"
  image_tag_mutability = "IMMUTABLE"

  image_scanning_configuration {
    scan_on_push = true
  }

  encryption_configuration {
    encryption_type = "AES256"
  }

  tags = {
    Service = "release-service"
  }
}

resource "aws_ecr_lifecycle_policy" "release_service" {
  repository = aws_ecr_repository.release_service.name

  policy = jsonencode({
    rules = [
      {
        rulePriority = 1
        description  = "Expire untagged images after 7 days"
        selection = {
          tagStatus   = "untagged"
          countType   = "sinceImagePushed"
          countUnit   = "days"
          countNumber = 7
        }
        action = { type = "expire" }
      },
      {
        rulePriority = 2
        description  = "Keep only the 10 most recent tagged images"
        selection = {
          tagStatus      = "tagged"
          tagPatternList = ["*"]
          countType      = "imageCountMoreThan"
          countNumber    = 10
        }
        action = { type = "expire" }
      }
    ]
  })
}

# Grafana du monitoring : image officielle reconstruite avec les paquets Alpine à jour (k8s/monitoring/grafana/Dockerfile)
resource "aws_ecr_repository" "grafana" {
  name                 = "neobank/grafana"
  image_tag_mutability = "IMMUTABLE"

  image_scanning_configuration {
    scan_on_push = true
  }

  encryption_configuration {
    encryption_type = "AES256"
  }

  tags = {
    Service = "monitoring"
  }
}

resource "aws_ecr_lifecycle_policy" "grafana" {
  repository = aws_ecr_repository.grafana.name

  policy = jsonencode({
    rules = [
      {
        rulePriority = 1
        description  = "Expire untagged images after 7 days"
        selection = {
          tagStatus   = "untagged"
          countType   = "sinceImagePushed"
          countUnit   = "days"
          countNumber = 7
        }
        action = { type = "expire" }
      },
      {
        rulePriority = 2
        description  = "Keep only the 10 most recent tagged images"
        selection = {
          tagStatus      = "tagged"
          tagPatternList = ["*"]
          countType      = "imageCountMoreThan"
          countNumber    = 10
        }
        action = { type = "expire" }
      }
    ]
  })
}
