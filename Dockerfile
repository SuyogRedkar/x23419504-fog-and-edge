# Use an official Python runtime as a parent image
FROM python:3.12.10

# Set working directory inside the container
WORKDIR /app

# Copy the current directory contents into the container at /app
COPY . /app

# Install any needed packages specified in requirements.txt
RUN pip install --no-cache-dir -r requirements.txt

# Make port 80 available (optional, only if your app needs it)
# EXPOSE 80

# Run colission_detector.py when the container launches
CMD ["python", "colission_detector.py"]
