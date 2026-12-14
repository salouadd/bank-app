variable "region" {
  description = "Région AWS"
  type        = string
  default     = "eu-west-1"
}

variable "instance_name" {
  description = "Tag Name de l'hôte K3s créé au Stage 1"
  type        = string
  default     = "neobank-app-host"
}

variable "data_volume_size" {
  description = "Taille du volume de données gp3 chiffré (Go)"
  type        = number
  default     = 20
}

variable "data_device_name" {
  description = "Nom de périphérique côté AWS (vu comme /dev/nvme1n1 sur une instance Nitro)"
  type        = string
  default     = "/dev/sdf"
}
