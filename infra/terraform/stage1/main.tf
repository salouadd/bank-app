# Stage 1 (plan_dep.pdf §12.2) : hôte EC2 et accès, 9 ressources.
# Accès opérateur par AWS SSM Session Manager (aucun port 22 ouvert) au lieu du SSH restreint à une IP :
# l'IP publique de l'opérateur change. La clé SSH reste utilisable à travers SSM (ProxyCommand).
# La fondation (VPC, sous-réseaux, IGW, ECR) existe déjà : elle est seulement lue (data sources), jamais modifiée.

data "aws_vpc" "deployment" {
  filter {
    name   = "tag:Name"
    values = [var.vpc_name]
  }
}

data "aws_subnet" "public_a" {
  vpc_id = data.aws_vpc.deployment.id

  filter {
    name   = "tag:Name"
    values = [var.subnet_name]
  }
}

# Ubuntu 24.04 LTS x86_64, AMI officielle Canonical (paramètre public SSM)
data "aws_ssm_parameter" "ubuntu_2404" {
  name = "/aws/service/canonical/ubuntu/server/24.04/stable/current/amd64/hvm/ebs-gp3/ami-id"
}

data "aws_caller_identity" "current" {}

# ---------------------------------------------------------------- 1-3. Security group et règles (aucune entrée SSH)

resource "aws_security_group" "app_host" {
  name        = "neobank-app-host"
  description = "NeoBank K3s host: HTTP public only, admin access via SSM"
  vpc_id      = data.aws_vpc.deployment.id

  tags = {
    Name = "neobank-app-host"
  }
}

resource "aws_vpc_security_group_ingress_rule" "http" {
  security_group_id = aws_security_group.app_host.id
  description       = "HTTP public (ingress K3s)"
  ip_protocol       = "tcp"
  from_port         = 80
  to_port           = 80
  cidr_ipv4         = "0.0.0.0/0"
}

resource "aws_vpc_security_group_ingress_rule" "https" {
  security_group_id = aws_security_group.app_host.id
  description       = "HTTPS public (Traefik, certificat Lets Encrypt)"
  ip_protocol       = "tcp"
  from_port         = 443
  to_port           = 443
  cidr_ipv4         = "0.0.0.0/0"
}

resource "aws_vpc_security_group_egress_rule" "all" {
  security_group_id = aws_security_group.app_host.id
  description       = "Sortie Internet (paquets, ECR, Groq)"
  ip_protocol       = "-1"
  cidr_ipv4         = "0.0.0.0/0"
}

# ---------------------------------------------------------------- 4. Paire de clés (SSH à travers SSM uniquement)

resource "aws_key_pair" "app_host" {
  key_name   = "neobank-app-host"
  public_key = trimspace(file(pathexpand(var.ssh_public_key_path)))
}

# ---------------------------------------------------------------- 5-8. IAM : rôle ECR pull-only et SSM

data "aws_iam_policy_document" "ec2_assume" {
  statement {
    actions = ["sts:AssumeRole"]

    principals {
      type        = "Service"
      identifiers = ["ec2.amazonaws.com"]
    }
  }
}

resource "aws_iam_role" "app_host" {
  name               = "neobank-app-host"
  description        = "Instance NeoBank K3s : lecture seule ECR et agent SSM"
  assume_role_policy = data.aws_iam_policy_document.ec2_assume.json
}

data "aws_iam_policy_document" "ecr_pull" {
  statement {
    sid       = "EcrAuth"
    actions   = ["ecr:GetAuthorizationToken"]
    resources = ["*"] # cette action n'accepte pas de ressource précise
  }

  statement {
    sid = "EcrPullNeobank"
    actions = [
      "ecr:BatchGetImage",
      "ecr:GetDownloadUrlForLayer",
      "ecr:BatchCheckLayerAvailability",
    ]
    resources = ["arn:aws:ecr:${var.region}:${data.aws_caller_identity.current.account_id}:repository/*"]
  }
}

resource "aws_iam_role_policy" "ecr_pull" {
  name   = "neobank-ecr-pull-only"
  role   = aws_iam_role.app_host.id
  policy = data.aws_iam_policy_document.ecr_pull.json
}

# Agent SSM (préinstallé dans l'AMI Ubuntu) : Session Manager sans port entrant
resource "aws_iam_role_policy_attachment" "ssm_core" {
  role       = aws_iam_role.app_host.name
  policy_arn = "arn:aws:iam::aws:policy/AmazonSSMManagedInstanceCore"
}

resource "aws_iam_instance_profile" "app_host" {
  name = "neobank-app-host"
  role = aws_iam_role.app_host.name
}

# ---------------------------------------------------------------- 9. Instance EC2

resource "aws_instance" "app_host" {
  ami                    = data.aws_ssm_parameter.ubuntu_2404.value
  instance_type          = var.instance_type
  subnet_id              = data.aws_subnet.public_a.id
  vpc_security_group_ids = [aws_security_group.app_host.id]
  key_name               = aws_key_pair.app_host.key_name
  iam_instance_profile   = aws_iam_instance_profile.app_host.name

  # IMDSv2 obligatoire, un seul saut : les pods ne peuvent pas lire les identifiants du rôle
  metadata_options {
    http_endpoint               = "enabled"
    http_tokens                 = "required"
    http_put_response_hop_limit = 1
  }

  root_block_device {
    volume_type           = "gp3"
    volume_size           = var.root_volume_size
    encrypted             = true
    delete_on_termination = true
  }

  user_data                   = templatefile("${path.module}/user-data.sh.tftpl", { swap_size_gb = var.swap_size_gb, region = var.region })
  user_data_replace_on_change = false

  tags = {
    Name = "neobank-app-host"
  }

  lifecycle {
    # Une nouvelle AMI Ubuntu publiée ne doit pas recréer le serveur
    ignore_changes = [ami]
  }
}

# IP publique fixe : le domaine tadbir-bank.duckdns.org pointe toujours vers la même adresse, même après un arrêt.
# Coût : ~3,65 $/mois, facturés aussi quand le serveur est arrêté (contrepartie acceptée le 15/12/2026).
resource "aws_eip" "app_host" {
  domain = "vpc"

  tags = {
    Name = "neobank-app-host"
  }

  lifecycle {
    # Perdre cette adresse casserait le DNS : Terraform refuse de la supprimer
    prevent_destroy = true
  }
}

resource "aws_eip_association" "app_host" {
  allocation_id = aws_eip.app_host.id
  instance_id   = aws_instance.app_host.id
}
