output "data_volume_id" {
  value = aws_ebs_volume.data.id
}

output "data_device_hint" {
  description = "Sur l'hôte Nitro, le volume apparaît en NVMe : le repérer par son numéro de série (= ID du volume sans tiret)"
  value       = "lsblk -o NAME,SERIAL | grep ${replace(aws_ebs_volume.data.id, "-", "")}"
}

output "release_service_repository_url" {
  value = aws_ecr_repository.release_service.repository_url
}
