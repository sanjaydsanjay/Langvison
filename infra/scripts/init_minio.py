import os
import time

import boto3
from botocore.exceptions import ClientError


def main() -> None:
    endpoint = os.environ.get("S3_ENDPOINT_URL", "http://minio:9000")
    access_key = os.environ.get("S3_ACCESS_KEY", "minioadmin")
    secret_key = os.environ.get("S3_SECRET_KEY", "minioadmin")
    region = os.environ.get("S3_REGION", "us-east-1")
    bucket = os.environ.get("S3_BUCKET", "linguavision-private")

    s3 = boto3.client(
        "s3",
        endpoint_url=endpoint,
        aws_access_key_id=access_key,
        aws_secret_access_key=secret_key,
        region_name=region,
    )

    for attempt in range(15):
        try:
            s3.list_buckets()
            break
        except Exception as exc:
            print(f"Waiting for MinIO ({attempt + 1}/15): {exc}")
            time.sleep(2)

    try:
        s3.head_bucket(Bucket=bucket)
        print(f"Bucket '{bucket}' already exists.")
    except ClientError:
        s3.create_bucket(Bucket=bucket)
        print(f"Created private bucket '{bucket}'.")

    # Expire intermediate temp chunks automatically after 1 day.
    s3.put_bucket_lifecycle_configuration(
        Bucket=bucket,
        LifecycleConfiguration={
            "Rules": [
                {
                    "ID": "expire-intermediate-24h",
                    "Status": "Enabled",
                    "Filter": {"Prefix": "intermediate/"},
                    "Expiration": {"Days": 1},
                }
            ]
        },
    )
    print("Configured 24h lifecycle expiration on 'intermediate/'.")


if __name__ == "__main__":
    main()
