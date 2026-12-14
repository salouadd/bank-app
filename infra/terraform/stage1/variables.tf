variable "region" {
  description = "Région AWS"
  type        = string
  default     = "eu-west-1"
}

variable "vpc_name" {
  description = "Nom (tag Name) du VPC de fondation existant, non géré par ce stage"
  type        = string
  default     = "deployment-vpc"
}

variable "subnet_name" {
  description = "Sous-réseau public où placer l'instance (eu-west-1a)"
  type        = string
  default     = "deployment-vpc-public-a"
}

variable "instance_type" {
  description = "Type d'instance : 2 vCPU, 8 GiB, x86_64, éligible free tier"
  type        = string
  default     = "m7i-flex.large"
}

variable "root_volume_size" {
  description = "Taille du disque racine gp3 chiffré (Go)"
  type        = number
  default     = 30
}

variable "ssh_public_key_path" {
  description = "Clé publique SSH importée comme paire de clés EC2, utilisée à travers SSM (la clé privée reste sur le poste)"
  type        = string
  default     = "~/.ssh/neobank-app-host.pub"
}

variable "swap_size_gb" {
  description = "Taille du fichier d'échange (marge mémoire pour les JVM sur 8 GiB)"
  type        = number
  default     = 4
}
